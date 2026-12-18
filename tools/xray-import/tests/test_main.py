import json
import threading
from collections.abc import Iterator
from http.server import BaseHTTPRequestHandler, HTTPServer

import pytest

from conftest import BASE_URL, GRAPHQL, JUNIT, found, ok
from xray_import import Response, TransportError, UrllibTransport, main

ENV = {"XRAY_CLIENT_ID": "id", "XRAY_CLIENT_SECRET": "secret", "XRAY_BASE_URL": BASE_URL}


@pytest.fixture
def args(write_file) -> list[str]:
    write_file("reports/a/TEST-1.xml", '<testsuite name="a"><testcase name="t"/></testsuite>')
    write_file("reports/b/TEST-2.xml", '<testsuite name="b"><testcase name="u"/></testsuite>')
    info = write_file("info.json", json.dumps({"fields": {"summary": "CI dev #7, backend"}}))
    root = info.removesuffix("info.json")
    return [
        "--format",
        "junit",
        "--results",
        f"{root}reports/**/TEST-*.xml",
        "--info",
        info,
        "--project",
        "RIA",
        "--test-plan",
        "RIA-1105",
        "--label",
        "ci-run-7-backend",
    ]


def run_main(argv, transport, clock, env=ENV) -> int:
    return main(argv, env, transport=transport, sleep=clock.sleep, monotonic=clock.monotonic)


def test_imports_every_matching_report_in_one_upload(args, transport, clock, capsys):
    transport.on(GRAPHQL, found(None)).on(JUNIT, ok({"key": "RIA-9"}))

    assert run_main(args, transport, clock) == 0

    body = transport.calls_to(JUNIT)[0].body.decode()
    assert 'name="a"' in body and 'name="b"' in body
    assert "RIA-9" in capsys.readouterr().out


def test_succeeds_without_calling_xray_when_no_report_matches(args, transport, clock, capsys):
    args[args.index("--results") + 1] = "/nowhere/*.xml"

    assert run_main(args, transport, clock) == 0

    assert transport.calls == []
    assert "No report matches" in capsys.readouterr().out


def test_fails_with_an_annotation_when_the_import_fails(args, transport, clock, capsys):
    transport.on(GRAPHQL, found(None)).on(JUNIT, Response(400, '{"error": "bad"}', {}))

    assert run_main(args, transport, clock) == 1

    assert "::error::" in capsys.readouterr().out


def test_fails_when_a_credential_is_missing(args, transport, clock, capsys):
    env = {"XRAY_CLIENT_ID": "id", "XRAY_CLIENT_SECRET": ""}

    assert run_main(args, transport, clock, env) == 1

    assert "XRAY_CLIENT_SECRET" in capsys.readouterr().out
    assert transport.calls == []


def test_fails_when_the_test_plan_is_empty(args, transport, clock, capsys):
    args[args.index("--test-plan") + 1] = ""

    assert run_main(args, transport, clock) == 1

    assert "--test-plan" in capsys.readouterr().out


def test_fails_when_the_info_is_not_json(args, transport, clock, write_file, capsys):
    args[args.index("--info") + 1] = write_file("bad.json", "{")

    assert run_main(args, transport, clock) == 1

    assert "bad.json" in capsys.readouterr().out


def test_rejects_an_unknown_format(args, transport, clock):
    args[args.index("--format") + 1] = "nunit"

    with pytest.raises(SystemExit):
        run_main(args, transport, clock)


class _Handler(BaseHTTPRequestHandler):
    def do_POST(self) -> None:  # noqa: N802 (http.server API)
        length = int(self.headers["Content-Length"])
        received = self.rfile.read(length)
        status = 200 if self.path == "/ok" else 504
        payload = json.dumps({"path": self.path, "body": received.decode()}).encode()
        self.send_response(status)
        self.send_header("Retry-After", "7")
        self.end_headers()
        self.wfile.write(payload)

    def log_message(self, *_: object) -> None:
        pass


@pytest.fixture
def server() -> Iterator[str]:
    httpd = HTTPServer(("127.0.0.1", 0), _Handler)
    thread = threading.Thread(target=httpd.serve_forever, daemon=True)
    thread.start()
    yield f"http://127.0.0.1:{httpd.server_port}"
    httpd.shutdown()
    httpd.server_close()


def test_transport_returns_the_status_body_and_headers(server):
    response = UrllibTransport().post(f"{server}/ok", b"hello", {}, 5)

    assert response.status == 200
    assert json.loads(response.body) == {"path": "/ok", "body": "hello"}
    assert response.headers["Retry-After"] == "7"


def test_transport_returns_error_statuses_as_responses(server):
    response = UrllibTransport().post(f"{server}/fail", b"", {}, 5)

    assert response.status == 504


def test_transport_raises_when_the_server_cannot_be_reached():
    with pytest.raises(TransportError):
        UrllibTransport().post("http://127.0.0.1:9/", b"", {}, 2)
