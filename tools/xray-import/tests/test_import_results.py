import json

import pytest

from conftest import AUTH, BASE_URL, CUCUMBER, GRAPHQL, JUNIT, found, ok
from xray_import import (
    POLL_DEADLINE_S,
    POLL_INTERVAL_S,
    ImportRequest,
    Response,
    TransportError,
    XrayClient,
    XrayImportError,
    import_results,
)

INFO = {"fields": {"summary": "CI dev #7, backend (abc1234)", "labels": ["ci-dev"]}}


def make_request(paths: list[str], fmt: str = "junit") -> ImportRequest:
    return ImportRequest(
        fmt=fmt,
        results=tuple(paths),
        info=INFO,
        project="RIA",
        test_plan_key="RIA-1105",
        label="ci-run-7-backend",
    )


@pytest.fixture
def junit(write_file) -> list[str]:
    return [write_file("a.xml", '<testsuite name="a"><testcase name="t"/></testsuite>')]


def run(transport, clock, request: ImportRequest) -> str:
    client = XrayClient(transport, BASE_URL, clock.sleep, clock.monotonic)
    return import_results(client, request, "id", "secret")


def test_returns_the_new_execution_when_xray_answers(transport, clock, junit):
    transport.on(GRAPHQL, found(None)).on(JUNIT, ok({"key": "RIA-9"}))

    assert run(transport, clock, make_request(junit)) == "RIA-9"

    assert len(transport.calls_to(JUNIT)) == 1


def test_skips_the_upload_when_the_run_was_already_imported(transport, clock, junit):
    transport.on(GRAPHQL, found("RIA-8"))

    assert run(transport, clock, make_request(junit)) == "RIA-8"

    assert transport.calls_to(JUNIT) == []


def test_searches_for_the_execution_by_its_run_label(transport, clock, junit):
    transport.on(GRAPHQL, found("RIA-8"))

    run(transport, clock, make_request(junit))

    variables = transport.calls_to(GRAPHQL)[0].json()["variables"]
    assert variables["jql"] == (
        'project = "RIA" AND issuetype = "Test Execution" AND labels = "ci-run-7-backend"'
    )


def test_uploads_when_the_first_search_fails(transport, clock, junit):
    transport.on(GRAPHQL, Response(502, "<!DOCTYPE html>", {})).on(JUNIT, ok({"key": "RIA-9"}))

    assert run(transport, clock, make_request(junit)) == "RIA-9"


def test_never_resends_after_a_gateway_timeout_and_finds_the_execution(transport, clock, junit):
    transport.on(GRAPHQL, found(None), found(None), found("RIA-9"))
    transport.on(JUNIT, Response(504, "<!DOCTYPE html><html>Gateway Timeout</html>", {}))

    assert run(transport, clock, make_request(junit)) == "RIA-9"

    assert len(transport.calls_to(JUNIT)) == 1
    assert clock.sleeps == [POLL_INTERVAL_S, POLL_INTERVAL_S]


def test_never_resends_after_the_connection_is_reset(transport, clock, junit):
    transport.on(GRAPHQL, found(None), found("RIA-9"))
    transport.on(JUNIT, TransportError("socket hang up"))

    assert run(transport, clock, make_request(junit)) == "RIA-9"

    assert len(transport.calls_to(JUNIT)) == 1


def test_keeps_waiting_when_a_search_fails_while_waiting(transport, clock, junit):
    transport.on(GRAPHQL, found(None), TransportError("reset"), found("RIA-9"))
    transport.on(JUNIT, Response(504, "", {}))

    assert run(transport, clock, make_request(junit)) == "RIA-9"


def test_fails_when_the_execution_never_appears(transport, clock, junit):
    transport.on(GRAPHQL, found(None)).on(JUNIT, Response(504, "", {}))

    with pytest.raises(XrayImportError, match="did not appear"):
        run(transport, clock, make_request(junit))

    assert len(transport.calls_to(JUNIT)) == 1
    assert clock.now >= POLL_DEADLINE_S


def test_fails_without_resending_when_xray_rejects_the_report(transport, clock, junit):
    error = {"error": "Issue with key RIA-143 is not a requirement."}
    rejected = Response(400, json.dumps(error), {})
    transport.on(GRAPHQL, found(None)).on(JUNIT, rejected)

    with pytest.raises(XrayImportError, match="RIA-143 is not a requirement"):
        run(transport, clock, make_request(junit))

    assert len(transport.calls_to(JUNIT)) == 1


def test_waits_and_resends_when_rate_limited(transport, clock, junit):
    limited = Response(429, '{"error": "Too many requests"}', {"Retry-After": "20"})
    transport.on(GRAPHQL, found(None)).on(JUNIT, limited, ok({"key": "RIA-9"}))

    assert run(transport, clock, make_request(junit)) == "RIA-9"

    assert len(transport.calls_to(JUNIT)) == 2
    assert clock.sleeps == [20]


def test_caps_the_wait_of_a_rate_limit(transport, clock, junit):
    limited = Response(429, "", {"Retry-After": "100000"})
    transport.on(GRAPHQL, found(None)).on(JUNIT, limited, ok({"key": "RIA-9"}))

    run(transport, clock, make_request(junit))

    assert clock.sleeps == [120]


def test_gives_up_after_repeated_rate_limits(transport, clock, junit):
    transport.on(GRAPHQL, found(None)).on(JUNIT, Response(429, "", {"Retry-After": "x"}))

    with pytest.raises(XrayImportError, match="rate limit"):
        run(transport, clock, make_request(junit))

    assert len(transport.calls_to(JUNIT)) == 4


def test_sends_the_info_with_the_label_and_the_test_plan(transport, clock, junit):
    transport.on(GRAPHQL, found(None)).on(JUNIT, ok({"key": "RIA-9"}))

    run(transport, clock, make_request(junit))

    body = transport.calls_to(JUNIT)[0].body.decode()
    assert '"labels": ["ci-dev", "ci-run-7-backend"]' in body
    assert '"xrayFields": {"testPlanKey": "RIA-1105"}' in body
    assert 'name="testInfo"' in body
    assert '<testcase name="t"' in body


def test_sends_cucumber_reports_without_test_info(transport, clock, write_file):
    report = write_file("cucumber.json", '[{"name": "feature"}]')
    transport.on(GRAPHQL, found(None)).on(CUCUMBER, ok({"key": "RIA-9"}))

    run(transport, clock, make_request([report], fmt="cucumber"))

    body = transport.calls_to(CUCUMBER)[0].body.decode()
    assert 'name="testInfo"' not in body
    assert '[{"name": "feature"}]' in body


def test_sends_the_bearer_token(transport, clock, junit):
    transport.on(GRAPHQL, found(None)).on(JUNIT, ok({"key": "RIA-9"}))

    run(transport, clock, make_request(junit))

    assert transport.calls_to(JUNIT)[0].headers["Authorization"] == "Bearer token-1"
    assert transport.calls_to(GRAPHQL)[0].headers["Authorization"] == "Bearer token-1"


def test_retries_authentication_after_a_server_error(transport, clock, junit):
    transport.on(AUTH, Response(503, "", {}), TransportError("reset"), ok("token-2"))
    transport.on(GRAPHQL, found("RIA-8"))

    run(transport, clock, make_request(junit))

    assert len(transport.calls_to(AUTH)) == 3
    assert transport.calls_to(GRAPHQL)[0].headers["Authorization"] == "Bearer token-2"


def test_fails_at_once_when_the_credentials_are_wrong(transport, clock, junit):
    transport.on(AUTH, Response(401, '{"error": "Authentication failed"}', {}))

    with pytest.raises(XrayImportError, match="Authentication failed"):
        run(transport, clock, make_request(junit))

    assert len(transport.calls_to(AUTH)) == 1


def test_fails_when_authentication_keeps_failing(transport, clock, junit):
    transport.on(AUTH, Response(503, "", {}))

    with pytest.raises(XrayImportError, match="authenticate"):
        run(transport, clock, make_request(junit))

    assert len(transport.calls_to(AUTH)) == 3


def test_treats_an_answer_without_a_key_as_unknown(transport, clock, junit):
    transport.on(GRAPHQL, found(None), found("RIA-9")).on(JUNIT, ok({"unexpected": True}))

    assert run(transport, clock, make_request(junit)) == "RIA-9"
