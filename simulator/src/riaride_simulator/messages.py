"""Builds and parses the MQTT messages defined in contracts/mqtt/."""

from __future__ import annotations

import re
import uuid
from dataclasses import dataclass
from datetime import UTC, datetime
from enum import StrEnum

from riaride_simulator.fleet import Position, Vehicle

FAULT_DESCRIPTIONS = {
    "BRAKES": "Brakes not responding",
    "FLAT_TYRE": "Flat tyre",
    "BATTERY": "Battery fault",
    "LOCK": "Lock mechanism jammed",
    "LIGHTS": "Lights not working",
}


# The forms the schema's "uuid" and "date-time" formats allow (RFC 4122, RFC 3339). uuid.UUID
# and datetime.fromisoformat alone accept more: braces, urn:uuid:, no dashes, a date with no
# time, a time with no offset. RFC 3339 sets no limit on the fraction of a second, and the
# platform's Java clock gives up to nine digits; fromisoformat keeps the first six (RIA-190).
_UUID = re.compile(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", re.IGNORECASE)
_DATE_TIME = re.compile(r"\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?(Z|[+-]\d{2}:\d{2})", re.ASCII)


class InvalidMessageError(ValueError):
    """A message from the platform that does not match its schema in contracts/mqtt/."""


class CommandType(StrEnum):
    UNLOCK = "UNLOCK"
    LOCK = "LOCK"
    SWAP_BATTERY = "SWAP_BATTERY"


@dataclass(frozen=True)
class Command:
    message_id: str  # canonical lower-case form, so one UUID written two ways is one id
    emitted_at: datetime
    command: CommandType
    hub_id: str | None


@dataclass(frozen=True)
class Registration:
    hub_id: str | None  # None while the vehicle is ridden
    position: Position


def timestamp(moment: datetime) -> str:
    """ISO 8601 in UTC with a Z suffix, to the millisecond."""
    if moment.tzinfo is None:
        raise ValueError("timestamps must be timezone-aware")
    return moment.astimezone(UTC).isoformat(timespec="milliseconds").replace("+00:00", "Z")


def new_message_id() -> str:
    return str(uuid.uuid4())


def telemetry(vehicle: Vehicle, emitted_at: datetime, message_id: str) -> dict:
    return {
        "messageId": message_id,
        "emittedAt": timestamp(emitted_at),
        "batteryPct": vehicle.battery_level,
        "lockState": vehicle.lock_state.value,
        "hubId": vehicle.hub_id,
        "position": {"lat": vehicle.position.lat, "lon": vehicle.position.lon},
    }


def fault_event(fault_code: str, emitted_at: datetime, message_id: str) -> dict:
    if fault_code not in FAULT_DESCRIPTIONS:
        raise ValueError(f"unknown fault code: {fault_code}")
    return {
        "messageId": message_id,
        "emittedAt": timestamp(emitted_at),
        "faultCode": fault_code,
        "description": FAULT_DESCRIPTIONS[fault_code],
    }


def status(online: bool, emitted_at: datetime | None = None) -> dict:
    message: dict = {"status": "ONLINE" if online else "OFFLINE"}
    if emitted_at is not None:
        message["emittedAt"] = timestamp(emitted_at)
    return message


def parse_command(payload: object) -> Command:
    """Check a decoded command against the contract and return it."""
    fields = _fields(payload, {"messageId", "emittedAt", "command", "hubId"})
    message_id = _message_id(fields)
    emitted_at = _emitted_at(fields)
    try:
        command = CommandType(fields.get("command"))
    except ValueError as error:
        raise InvalidMessageError("command must be UNLOCK, LOCK or SWAP_BATTERY") from error
    return Command(message_id, emitted_at, command, _hub_id(fields))


def parse_registration(payload: object) -> Registration:
    """Check a decoded vehicle registration against the contract and return it."""
    fields = _fields(payload, {"messageId", "emittedAt", "hubId", "position"})
    _message_id(fields)
    _emitted_at(fields)
    if "hubId" not in fields:
        raise InvalidMessageError("hubId is required")
    return Registration(_hub_id(fields), _position(fields.get("position")))


def _fields(payload: object, allowed: set[str]) -> dict:
    if not isinstance(payload, dict):
        raise InvalidMessageError("a message must be a JSON object")
    unknown = set(payload) - allowed
    if unknown:
        raise InvalidMessageError(f"unknown fields: {sorted(unknown)}")
    return payload


def _message_id(fields: dict) -> str:
    """The messageId in canonical lower-case form."""
    message_id = fields.get("messageId")
    if not isinstance(message_id, str) or not _UUID.fullmatch(message_id):
        raise InvalidMessageError("messageId must be a UUID")
    return str(uuid.UUID(message_id))


def _emitted_at(fields: dict) -> datetime:
    raw = fields.get("emittedAt")
    if not isinstance(raw, str):
        raise InvalidMessageError("emittedAt is required")
    not_a_date_time = "emittedAt must be an RFC 3339 date-time with an offset"
    if not _DATE_TIME.fullmatch(raw):
        raise InvalidMessageError(not_a_date_time)
    try:
        return datetime.fromisoformat(raw)
    except ValueError as error:  # matches the pattern but is not a date, such as month 13
        raise InvalidMessageError(not_a_date_time) from error


def _hub_id(fields: dict) -> str | None:
    hub_id = fields.get("hubId")
    if hub_id is not None and (not isinstance(hub_id, str) or not hub_id):
        raise InvalidMessageError("hubId must be a non-empty string or null")
    return hub_id


def _position(raw: object) -> Position:
    if not isinstance(raw, dict) or set(raw) != {"lat", "lon"}:
        raise InvalidMessageError("position must have lat and lon, and nothing else")
    # bool is an int in Python, but not a number in the schema.
    if any(isinstance(v, bool) or not isinstance(v, int | float) for v in raw.values()):
        raise InvalidMessageError("lat and lon must be numbers")
    try:
        return Position(raw["lat"], raw["lon"])
    except ValueError as error:
        raise InvalidMessageError(str(error)) from error
