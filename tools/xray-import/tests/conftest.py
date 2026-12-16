import json
from collections.abc import Callable, Mapping
from dataclasses import dataclass, field

import pytest

from xray_import import Response, TransportError

BASE_URL = "https://xray.example"

Reply = Response | TransportError


@dataclass
class Call:
    url: str
    body: bytes
    headers: Mapping[str, str]
    timeout: float

    def json(self) -> dict:
        return json.loads(self.body)


@dataclass
class FakeTransport:
    """Answers each endpoint from its own queue of replies; the last reply repeats."""

    replies: dict[str, list[Reply]] = field(default_factory=dict)
    calls: list[Call] = field(default_factory=list)

    def on(self, path: str, *replies: Reply) -> "FakeTransport":
        self.replies[path] = list(replies)
        return self

    def post(
        self, url: str, body: bytes, headers: Mapping[str, str], timeout: float
    ) -> Response:
        self.calls.append(Call(url, body, headers, timeout))
        path = url.removeprefix(BASE_URL)
        queue = self.replies[path]
        reply = queue.pop(0) if len(queue) > 1 else queue[0]
        if isinstance(reply, TransportError):
            raise reply
        return reply

    def calls_to(self, path: str) -> list[Call]:
        return [call for call in self.calls if call.url == BASE_URL + path]


@dataclass
class FakeClock:
    now: float = 0.0
    sleeps: list[float] = field(default_factory=list)

    def sleep(self, seconds: float) -> None:
        self.sleeps.append(seconds)
        self.now += seconds

    def monotonic(self) -> float:
        return self.now


def ok(body: object) -> Response:
    return Response(200, json.dumps(body), {})


def found(key: str | None) -> Response:
    results = [{"jira": {"key": key}}] if key else []
    return ok({"data": {"getTestExecutions": {"total": len(results), "results": results}}})


AUTH = "/api/v2/authenticate"
GRAPHQL = "/api/v2/graphql"
JUNIT = "/api/v2/import/execution/junit/multipart"
CUCUMBER = "/api/v2/import/execution/cucumber/multipart"


@pytest.fixture
def clock() -> FakeClock:
    return FakeClock()


@pytest.fixture
def transport() -> FakeTransport:
    return FakeTransport().on(AUTH, ok("token-1"))


@pytest.fixture
def write_file(tmp_path) -> Callable[[str, str], str]:
    def write(name: str, content: str) -> str:
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
        return str(path)

    return write
