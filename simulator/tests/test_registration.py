"""Vehicles the platform registers (RIA-1143): the simulator starts simulating them."""

import json
import random

import pytest

from riaride_simulator import topics
from riaride_simulator.config import Config
from riaride_simulator.fleet import LockState
from riaride_simulator.simulator import Simulator
from tests.conftest import HUB_PRAIA, command, registration

TELEMETRY = "riaride/vehicles/EB-900/telemetry"
COMMANDS = "riaride/vehicles/EB-900/commands"
REGISTRATION = "riaride/vehicles/EB-900/registration"
NEW_HUB = "33333333-3333-4333-8333-333333333333"


def test_registered_vehicle_reports_telemetry_at_once(simulator, publisher):
    simulator.start()

    simulator.handle_message(REGISTRATION, registration(HUB_PRAIA))

    latest = publisher.on(TELEMETRY)[-1]
    assert latest["hubId"] == HUB_PRAIA
    assert latest["lockState"] == "LOCKED"
    assert latest["batteryPct"] == 100


def test_registered_vehicle_is_reported_on_every_tick(simulator, publisher):
    simulator.start()
    simulator.handle_message(REGISTRATION, registration(HUB_PRAIA))

    simulator.tick()

    assert len(publisher.on(TELEMETRY)) == 2


def test_registered_vehicle_answers_unlock_and_lock(simulator, publisher):
    simulator.start()
    simulator.handle_message(REGISTRATION, registration(HUB_PRAIA))

    simulator.handle_message(COMMANDS, command("UNLOCK"))
    unlocked = publisher.on(TELEMETRY)[-1]
    simulator.handle_message(COMMANDS, command("LOCK", hub_id=HUB_PRAIA))
    locked = publisher.on(TELEMETRY)[-1]

    assert (unlocked["lockState"], unlocked["hubId"]) == ("UNLOCKED", None)
    assert (locked["lockState"], locked["hubId"]) == ("LOCKED", HUB_PRAIA)


def test_a_hub_the_fleet_file_does_not_have_is_learned_from_the_registration(
    simulator, publisher, fleet
):
    simulator.start()
    simulator.handle_message(REGISTRATION, registration(NEW_HUB, lat=40.7, lon=-8.6))
    simulator.handle_message(COMMANDS, command("UNLOCK"))

    simulator.handle_message(COMMANDS, command("LOCK", hub_id=NEW_HUB))

    latest = publisher.on(TELEMETRY)[-1]
    assert latest["hubId"] == NEW_HUB
    assert latest["position"] == {"lat": 40.7, "lon": -8.6}


def test_vehicle_registered_with_no_hub_is_being_ridden(simulator, publisher):
    simulator.start()

    simulator.handle_message(REGISTRATION, registration(None, lat=40.7, lon=-8.6))

    latest = publisher.on(TELEMETRY)[-1]
    assert latest["lockState"] == "UNLOCKED"
    assert latest["hubId"] is None


def test_registration_of_a_known_vehicle_changes_nothing(simulator, publisher, fleet):
    simulator.start()
    published = len(publisher.published)

    simulator.handle_message("riaride/vehicles/EB-101/registration", registration(NEW_HUB))

    assert fleet.vehicles["EB-101"].hub_id == HUB_PRAIA
    assert len(publisher.published) == published


def test_repeated_registration_keeps_the_vehicle_state(simulator, publisher, fleet):
    simulator.start()
    simulator.handle_message(REGISTRATION, registration(HUB_PRAIA))
    simulator.handle_message(COMMANDS, command("UNLOCK"))

    simulator.handle_message(REGISTRATION, registration(HUB_PRAIA))

    assert fleet.vehicles["EB-900"].lock_state is LockState.UNLOCKED


@pytest.mark.parametrize(
    "payload",
    [
        b"",
        b"not json",
        b"\xff\xfe",
        b"[]",
        json.dumps({"hubId": HUB_PRAIA}).encode(),
        registration(""),
        registration(HUB_PRAIA, lat=91.0),
        registration(HUB_PRAIA, lon=181.0),
        registration(HUB_PRAIA, lat="40.6"),
        registration(HUB_PRAIA, lat=True),
        registration(HUB_PRAIA, extra=1),
        registration(HUB_PRAIA, messageId="not-a-uuid"),
        registration(HUB_PRAIA, emittedAt="yesterday"),
    ],
)
def test_invalid_registration_is_ignored(simulator, publisher, fleet, payload):
    simulator.handle_message(REGISTRATION, payload)

    assert "EB-900" not in fleet.vehicles
    assert publisher.published == []


def test_codes_with_an_ignored_prefix_are_left_to_whoever_stands_in_for_them(
    fleet, publisher, clock, ids
):
    simulator = Simulator(
        fleet, publisher, clock, random.Random(42), new_id=ids, ignored_prefixes=("E2E-",)
    )

    simulator.handle_message("riaride/vehicles/E2E-1/registration", registration(HUB_PRAIA))
    simulator.handle_message(REGISTRATION, registration(HUB_PRAIA))

    assert "E2E-1" not in fleet.vehicles
    assert "EB-900" in fleet.vehicles


def test_message_on_another_topic_is_ignored(simulator, publisher):
    simulator.handle_message("riaride/vehicles/EB-101/telemetry", b"{}")

    assert publisher.published == []


@pytest.mark.parametrize(
    ("topic", "vehicle_id"),
    [
        (REGISTRATION, "EB-900"),
        ("riaride/vehicles//registration", None),
        (COMMANDS, None),
        ("other/vehicles/EB-900/registration", None),
    ],
)
def test_vehicle_id_is_read_from_the_registration_topic(topic, vehicle_id):
    assert topics.vehicle_id_from_registration_topic(topic) == vehicle_id


@pytest.mark.parametrize(
    ("value", "prefixes"),
    [(None, ()), ("", ()), ("E2E-", ("E2E-",)), (" E2E- , TEST-,", ("E2E-", "TEST-"))],
)
def test_ignored_prefixes_come_from_the_environment(value, prefixes):
    env = {} if value is None else {"IGNORED_VEHICLE_PREFIXES": value}

    assert Config.from_env(env).ignored_vehicle_prefixes == prefixes
