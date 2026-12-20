"""Integration tests (need Docker): the simulator against a real Mosquitto broker.

Run apart from the unit tests with `python -m pytest -m integration`. They cover the paho-mqtt
wiring that the unit tests replace with a fake publisher: connecting, the retained status,
an UNLOCK round trip, reconnecting after the broker restarts, and the OFFLINE status on stop.
"""

from __future__ import annotations

import json
import queue
import socket
import threading
import time
import uuid
from collections.abc import Callable
from datetime import UTC, datetime
from pathlib import Path

import paho.mqtt.client as mqtt
import pytest
from testcontainers.core.container import DockerContainer
from testcontainers.core.waiting_utils import wait_for_logs

from riaride_simulator import topics
from riaride_simulator.__main__ import run
from riaride_simulator.config import Config
from tests.test_contract import validate

pytestmark = pytest.mark.integration

MOSQUITTO_IMAGE = "eclipse-mosquitto:2.0"
MOSQUITTO_CONF = Path(__file__).resolve().parents[2] / "mosquitto" / "mosquitto.conf"
TIMEOUT_SECONDS = 30
# A restarted container does not always close the old connection (Docker Desktop keeps the
# forwarded port open), so the simulator notices only through the keepalive, after about
# twice this. The default of 30 s would exceed TIMEOUT_SECONDS.
KEEPALIVE_SECONDS = 5
# A hub of the default fleet (src/riaride_simulator/fleet.json), where bikes can be docked.
DEFAULT_FLEET_HUB = "3249f7af-8922-558b-be13-7de56e9b83d4"
TELEMETRY_101 = topics.telemetry_topic("EB-101")
COMMANDS_101 = "riaride/vehicles/EB-101/commands"

Message = tuple[str, dict, bool]  # topic, payload, retained


def _free_port() -> int:
    with socket.socket() as probe:
        probe.bind(("127.0.0.1", 0))
        return probe.getsockname()[1]


class Broker:
    def __init__(self, container: DockerContainer, host: str, port: int) -> None:
        self.container = container
        self.host = host
        self.port = port

    def restart(self) -> None:
        # The host port is fixed, so it survives the restart; persistence is off, so the
        # restarted broker has no retained messages.
        self.container.get_wrapped_container().restart()


class Watcher:
    """A test client that records every message on the topics it subscribes to."""

    def __init__(self, broker: Broker, *subscriptions: str) -> None:
        self.messages: queue.Queue[Message] = queue.Queue()
        self._subscribed = threading.Event()
        self._client = mqtt.Client(
            mqtt.CallbackAPIVersion.VERSION2, client_id=f"test-watcher-{uuid.uuid4()}"
        )
        self._client.on_connect = lambda client, *_: client.subscribe(
            [(topic, 1) for topic in subscriptions]
        )
        self._client.on_subscribe = lambda *_: self._subscribed.set()
        self._client.on_message = lambda _client, _userdata, message: self.messages.put(
            (message.topic, json.loads(message.payload), bool(message.retain))
        )
        deadline = time.monotonic() + TIMEOUT_SECONDS
        while True:  # the broker may still be starting after a restart
            try:
                self._client.connect(broker.host, broker.port)
                break
            except OSError:
                if time.monotonic() > deadline:
                    raise
                time.sleep(0.5)
        self._client.loop_start()
        assert self._subscribed.wait(TIMEOUT_SECONDS), "the watcher could not subscribe"

    def publish(self, topic: str, payload: dict, retain: bool = False) -> None:
        info = self._client.publish(topic, json.dumps(payload), qos=1, retain=retain)
        info.wait_for_publish(TIMEOUT_SECONDS)

    def wait_for(self, matches: Callable[[Message], bool]) -> Message:
        deadline = time.monotonic() + TIMEOUT_SECONDS
        while (remaining := deadline - time.monotonic()) > 0:
            try:
                message = self.messages.get(timeout=remaining)
            except queue.Empty:
                break
            if matches(message):
                return message
        raise AssertionError("no matching message within the timeout")

    def close(self) -> None:
        self._client.disconnect()
        self._client.loop_stop()


@pytest.fixture
def broker():
    port = _free_port()
    container = (
        DockerContainer(MOSQUITTO_IMAGE)
        .with_bind_ports(1883, port)
        .with_volume_mapping(str(MOSQUITTO_CONF), "/mosquitto/config/mosquitto.conf", "ro")
    )
    with container:
        wait_for_logs(container, "running", timeout=TIMEOUT_SECONDS)
        yield Broker(container, container.get_container_host_ip(), port)


@pytest.fixture
def watchers():
    opened: list[Watcher] = []

    def open_watcher(broker: Broker, *subscriptions: str) -> Watcher:
        watcher = Watcher(broker, *subscriptions)
        opened.append(watcher)
        return watcher

    yield open_watcher
    for watcher in opened:
        watcher.close()


def _run_simulator(broker: Broker, fault_probability: float):
    stop = threading.Event()
    config = Config(
        mqtt_host=broker.host,
        mqtt_port=broker.port,
        mqtt_keepalive_seconds=KEEPALIVE_SECONDS,
        telemetry_interval_seconds=0.5,
        fault_probability=fault_probability,
        random_seed=1,
    )
    thread = threading.Thread(target=run, args=(config, stop), daemon=True)
    thread.start()
    return stop, thread


@pytest.fixture
def simulator(broker):
    """Runs the simulator as `python -m riaride_simulator` would; the event stops it."""
    stop, thread = _run_simulator(broker, fault_probability=0.0)
    yield stop, thread
    stop.set()
    thread.join(TIMEOUT_SECONDS)


@pytest.fixture
def faulty_simulator(broker):
    """A simulator whose vehicles raise a fault on every tick."""
    stop, thread = _run_simulator(broker, fault_probability=1.0)
    yield stop, thread
    stop.set()
    thread.join(TIMEOUT_SECONDS)


def _status(expected: str) -> Callable[[Message], bool]:
    return lambda message: message[0] == topics.STATUS_TOPIC and message[1]["status"] == expected


def _retained_status(expected: str) -> Callable[[Message], bool]:
    status = _status(expected)
    return lambda message: status(message) and message[2]


def _wait_until_running(broker: Broker, watchers) -> None:
    watchers(broker, TELEMETRY_101).wait_for(lambda message: message[0] == TELEMETRY_101)


def test_connects_announces_online_retained_and_publishes_telemetry(broker, simulator, watchers):
    _wait_until_running(broker, watchers)

    # A client that subscribes later still gets the status, because it is retained.
    watchers(broker, topics.STATUS_TOPIC).wait_for(_retained_status("ONLINE"))


def test_unlock_round_trip(broker, simulator, watchers):
    watcher = watchers(broker, TELEMETRY_101)
    watcher.wait_for(lambda message: message[0] == TELEMETRY_101)

    watcher.publish(
        COMMANDS_101,
        {
            "messageId": str(uuid.uuid4()),
            "emittedAt": datetime.now(UTC).isoformat().replace("+00:00", "Z"),
            "command": "UNLOCK",
        },
    )

    watcher.wait_for(
        lambda message: message[0] == TELEMETRY_101 and message[1]["lockState"] == "UNLOCKED"
    )


def _registration() -> dict:
    return {
        "messageId": str(uuid.uuid4()),
        "emittedAt": datetime.now(UTC).isoformat().replace("+00:00", "Z"),
        "hubId": "3249f7af-8922-558b-be13-7de56e9b83d4",
        "position": {"lat": 40.6405, "lon": -8.7538},
    }


# RIA-1143: the platform may publish the registration before or after the simulator subscribes.
@pytest.mark.parametrize("simulator_running", [True, False])
def test_simulates_a_registered_vehicle(broker, watchers, request, simulator_running):
    telemetry = topics.telemetry_topic("EB-900")
    watcher = watchers(broker, telemetry, TELEMETRY_101)
    if simulator_running:
        request.getfixturevalue("simulator")
        watcher.wait_for(lambda message: message[0] == TELEMETRY_101)

    watcher.publish("riaride/vehicles/EB-900/registration", _registration(), retain=True)
    if not simulator_running:
        request.getfixturevalue("simulator")

    watcher.wait_for(lambda message: message[0] == telemetry)


def test_announces_online_again_after_the_broker_restarts(broker, simulator, watchers):
    _wait_until_running(broker, watchers)

    broker.restart()

    # The restarted broker lost the retained ONLINE, so any ONLINE now comes from the reconnect.
    # This client may subscribe before the simulator reconnects, and a live message reaches an
    # existing subscriber without the retain flag.
    watchers(broker, topics.STATUS_TOPIC).wait_for(_status("ONLINE"))
    # A client that subscribes after the reconnect gets it as the retained status.
    watchers(broker, topics.STATUS_TOPIC).wait_for(_retained_status("ONLINE"))


def test_publishes_offline_retained_when_stopped(broker, simulator, watchers):
    stop, thread = simulator
    _wait_until_running(broker, watchers)

    stop.set()
    thread.join(TIMEOUT_SECONDS)

    assert not thread.is_alive()
    watchers(broker, topics.STATUS_TOPIC).wait_for(_retained_status("OFFLINE"))


def test_messages_on_the_broker_match_the_contracts(broker, simulator, watchers, schemas):
    watcher = watchers(broker, TELEMETRY_101, topics.STATUS_TOPIC)
    # The retained status arrives on subscribing; wait_for drops what it does not match, so the
    # status is read first.
    status = watcher.wait_for(_status("ONLINE"))
    telemetry = watcher.wait_for(lambda message: message[0] == TELEMETRY_101)

    validate(schemas["telemetry"], telemetry[1])
    validate(schemas["simulator-status"], status[1])


def test_fault_event_is_published_on_the_events_topic(broker, faulty_simulator, watchers, schemas):
    events = topics.events_topic("EB-101")
    watcher = watchers(broker, events)

    event = watcher.wait_for(lambda message: message[0] == events)

    validate(schemas["fault-event"], event[1])
    assert event[1]["faultCode"]


def test_lock_round_trip_docks_the_bike_at_the_hub(broker, simulator, watchers):
    watcher = watchers(broker, TELEMETRY_101)
    watcher.wait_for(lambda message: message[0] == TELEMETRY_101)
    now = datetime.now(UTC).isoformat().replace("+00:00", "Z")
    watcher.publish(
        COMMANDS_101, {"messageId": str(uuid.uuid4()), "emittedAt": now, "command": "UNLOCK"}
    )
    watcher.wait_for(
        lambda message: message[0] == TELEMETRY_101 and message[1]["lockState"] == "UNLOCKED"
    )

    watcher.publish(
        COMMANDS_101,
        {
            "messageId": str(uuid.uuid4()),
            "emittedAt": now,
            "command": "LOCK",
            "hubId": DEFAULT_FLEET_HUB,
        },
    )

    docked = watcher.wait_for(
        lambda message: (
            message[0] == TELEMETRY_101
            and message[1]["lockState"] == "LOCKED"
            and message[1]["hubId"] == DEFAULT_FLEET_HUB
        )
    )
    assert docked[1]["hubId"] == DEFAULT_FLEET_HUB
