"""Imports CI test reports into Xray Cloud, once per report (QA Manual, section 2.3).

Xray Cloud's gateway answers 504 after about three minutes while a large import is still
running, and the import then finishes anyway. Sending the report again creates a second Test
Execution and lengthens Xray's queue, so later imports time out too. This script therefore
sends a report at most once (apart from a 429, which Xray did not process): after any
answer that leaves the outcome unknown, it waits for the Test Execution to appear instead.

Each Test Execution carries a label unique to the CI run and report kind. The script looks for
it before sending, so running the import again for the same CI run never creates a duplicate.

Standard library only. Credentials come from XRAY_CLIENT_ID and XRAY_CLIENT_SECRET.
"""

from __future__ import annotations

import argparse
import copy
import glob
import http.client
import json
import os
import sys
import time
import urllib.error
import urllib.request
import uuid

# Reports come from this repository's own CI artifacts. The standard library parser
# resolves no external entities, and expat limits entity expansion.
import xml.etree.ElementTree as ET  # noqa: N817
from collections.abc import Callable, Mapping, Sequence
from dataclasses import dataclass
from pathlib import Path
from typing import Protocol

DEFAULT_BASE_URL = "https://xray.cloud.getxray.app"
AUTH_ATTEMPTS = 3
AUTH_BACKOFF_S = 10
REQUEST_TIMEOUT_S = 60
UPLOAD_TIMEOUT_S = 600
POLL_INTERVAL_S = 30
POLL_DEADLINE_S = 1800
RATE_LIMIT_RETRIES = 3
MAX_RETRY_AFTER_S = 120
DEFAULT_RETRY_AFTER_S = 60
FORMATS = ("junit", "cucumber")

FIND_EXECUTION_QUERY = """
query FindExecution($jql: String!) {
  getTestExecutions(jql: $jql, limit: 1) { total results { jira(fields: ["key"]) } }
}
"""


class XrayImportError(Exception):
    """The report could not be imported; the message says why."""


class TransportError(Exception):
    """No HTTP answer: the connection failed, was reset or timed out."""


@dataclass(frozen=True)
class Response:
    """An HTTP answer."""

    status: int
    body: str
    headers: Mapping[str, str]

    def json(self) -> object:
        """The body as JSON, or None when it is not JSON (for example a gateway's HTML page)."""
        try:
            return json.loads(self.body)
        except ValueError:
            return None


class Transport(Protocol):
    """Sends a POST request."""

    def post(self, url: str, body: bytes, headers: Mapping[str, str], timeout: float) -> Response:
        """Posts the body and returns the answer, whatever its status."""


class UrllibTransport:
    """Transport over urllib. Error statuses are answers; only network failures raise."""

    def post(self, url: str, body: bytes, headers: Mapping[str, str], timeout: float) -> Response:
        request = urllib.request.Request(url, data=body, headers=dict(headers), method="POST")
        try:
            with urllib.request.urlopen(request, timeout=timeout) as answer:  # noqa: S310
                return Response(answer.status, _decode(answer.read()), dict(answer.headers))
        except urllib.error.HTTPError as error:
            return Response(error.code, _decode(error.read()), dict(error.headers or {}))
        except (OSError, http.client.HTTPException) as error:
            raise TransportError(f"{type(error).__name__}: {error}") from error


def _decode(data: bytes) -> str:
    return data.decode("utf-8", errors="replace")


@dataclass(frozen=True)
class Part:
    """One part of a multipart/form-data body."""

    name: str
    filename: str
    content_type: str
    data: bytes


def encode_multipart(parts: Sequence[Part], boundary: str) -> tuple[bytes, str]:
    """Encodes the parts as multipart/form-data; returns the body and its content type."""
    chunks: list[bytes] = []
    for part in parts:
        chunks.append(
            f"--{boundary}\r\n"
            f'Content-Disposition: form-data; name="{part.name}"; filename="{part.filename}"\r\n'
            f"Content-Type: {part.content_type}\r\n\r\n".encode()
        )
        chunks.append(part.data)
        chunks.append(b"\r\n")
    chunks.append(f"--{boundary}--\r\n".encode())
    return b"".join(chunks), f"multipart/form-data; boundary={boundary}"


def merge_junit(paths: Sequence[str]) -> bytes:
    """Merges JUnit XML reports into one <testsuites> document, so one import covers them all."""
    merged = ET.Element("testsuites")
    for path in paths:
        try:
            root = ET.parse(path).getroot()
        except ET.ParseError as error:
            raise XrayImportError(f"{path} is not valid XML: {error}") from error
        if root.tag == "testsuite":
            merged.append(root)
        elif root.tag == "testsuites":
            merged.extend(list(root))
        else:
            raise XrayImportError(f"{path} is not a JUnit report (root element <{root.tag}>).")
    return ET.tostring(merged, encoding="utf-8", xml_declaration=True)


def execution_info(
    info: Mapping[str, object], project: str, test_plan_key: str, label: str
) -> dict:
    """The Test Execution's fields, with the run label, project and Test Plan added."""
    result = copy.deepcopy(dict(info))
    fields = dict(result.get("fields") or {})
    labels = list(fields.get("labels") or [])
    fields["labels"] = labels if label in labels else [*labels, label]
    fields["project"] = {"key": project}
    fields.setdefault("issuetype", {"name": "Test Execution"})
    result["fields"] = fields
    result["xrayFields"] = {**dict(result.get("xrayFields") or {}), "testPlanKey": test_plan_key}
    return result


@dataclass(frozen=True)
class Imported:
    key: str


@dataclass(frozen=True)
class Rejected:
    message: str


@dataclass(frozen=True)
class RateLimited:
    retry_after: float


@dataclass(frozen=True)
class Unknown:
    reason: str


UploadOutcome = Imported | Rejected | RateLimited | Unknown


def _error_text(response: Response) -> str:
    payload = response.json()
    if isinstance(payload, dict) and payload.get("error"):
        return str(payload["error"])
    return f"HTTP {response.status}: {response.body[:300]}"


def _retry_after(response: Response) -> float:
    try:
        seconds = float(response.headers.get("Retry-After", ""))
    except ValueError:
        seconds = DEFAULT_RETRY_AFTER_S
    return min(max(seconds, 1.0), MAX_RETRY_AFTER_S)


def classify_upload(response: Response) -> UploadOutcome:
    """What an import answer says about the import.

    Only a JSON answer with a key, a 429 or a 4xx with Xray's error message is certain. A 5xx,
    a 408 or a non-JSON body (a gateway's HTML page) leaves the import possibly running.
    """
    payload = response.json()
    if response.status == 200 and isinstance(payload, dict) and payload.get("key"):
        return Imported(str(payload["key"]))
    if response.status == 429:
        return RateLimited(_retry_after(response))
    if 400 <= response.status < 500 and response.status != 408 and isinstance(payload, dict):
        return Rejected(_error_text(response))
    return Unknown(f"HTTP {response.status}: {response.body[:200]}")


class XrayClient:
    """The few Xray Cloud API calls the import needs."""

    def __init__(
        self,
        transport: Transport,
        base_url: str,
        sleep: Callable[[float], None],
        monotonic: Callable[[], float],
    ) -> None:
        self._transport = transport
        self._base_url = base_url.rstrip("/")
        self.sleep = sleep
        self.monotonic = monotonic

    def authenticate(self, client_id: str, client_secret: str) -> str:
        """Exchanges the API key for a token; retries only failures that are not a refusal."""
        body = json.dumps({"client_id": client_id, "client_secret": client_secret}).encode()
        headers = {"Content-Type": "application/json"}
        last = ""
        for attempt in range(1, AUTH_ATTEMPTS + 1):
            try:
                response = self._post("/api/v2/authenticate", body, headers, REQUEST_TIMEOUT_S)
            except TransportError as error:
                last = str(error)
            else:
                token = response.json()
                if response.status == 200 and isinstance(token, str) and token:
                    return token
                if 400 <= response.status < 500 and response.status not in (408, 429):
                    raise XrayImportError(f"Xray refused the API key: {_error_text(response)}")
                last = f"HTTP {response.status}"
            if attempt < AUTH_ATTEMPTS:
                self.sleep(AUTH_BACKOFF_S * attempt)
        raise XrayImportError(f"Could not authenticate with Xray ({last}).")

    def find_execution(self, token: str, project: str, label: str) -> str | None:
        """The key of the Test Execution with this label, or None. Raises on a failed search."""
        jql = f'project = "{project}" AND issuetype = "Test Execution" AND labels = "{label}"'
        body = json.dumps({"query": FIND_EXECUTION_QUERY, "variables": {"jql": jql}}).encode()
        response = self._post(
            "/api/v2/graphql", body, _auth(token, "application/json"), REQUEST_TIMEOUT_S
        )
        payload = response.json()
        try:
            results = payload["data"]["getTestExecutions"]["results"]  # type: ignore[index]
        except (TypeError, KeyError) as error:
            raise TransportError(f"Search failed: {_error_text(response)}") from error
        return str(results[0]["jira"]["key"]) if results else None

    def upload(self, token: str, fmt: str, body: bytes, content_type: str) -> UploadOutcome:
        """Sends the report once and classifies the answer."""
        path = f"/api/v2/import/execution/{fmt}/multipart"
        try:
            response = self._post(path, body, _auth(token, content_type), UPLOAD_TIMEOUT_S)
        except TransportError as error:
            return Unknown(str(error))
        return classify_upload(response)

    def _post(self, path: str, body: bytes, headers: Mapping[str, str], timeout: float) -> Response:
        return self._transport.post(self._base_url + path, body, headers, timeout)


def _auth(token: str, content_type: str) -> dict[str, str]:
    return {"Authorization": f"Bearer {token}", "Content-Type": content_type}


@dataclass(frozen=True)
class ImportRequest:
    """One report kind of one CI run, to become one Test Execution."""

    fmt: str
    results: tuple[str, ...]
    info: Mapping[str, object]
    project: str
    test_plan_key: str
    label: str


def build_body(request: ImportRequest) -> tuple[bytes, str]:
    """The multipart body of the import: the Test Execution's info, the results and, for
    JUnit, the project of the Tests it creates."""
    info = execution_info(request.info, request.project, request.test_plan_key, request.label)
    parts = [Part("info", "info.json", "application/json", json.dumps(info).encode())]
    if request.fmt == "junit":
        parts.append(Part("results", "results.xml", "text/xml", merge_junit(request.results)))
        test_info = {"fields": {"project": {"key": request.project}}}
        parts.append(
            Part("testInfo", "testInfo.json", "application/json", json.dumps(test_info).encode())
        )
    else:
        parts.append(
            Part("results", "results.json", "application/json", _merge_cucumber(request.results))
        )
    return encode_multipart(parts, f"xray-{uuid.uuid4().hex}")


def _merge_cucumber(paths: Sequence[str]) -> bytes:
    features: list[object] = []
    for path in paths:
        try:
            content = json.loads(Path(path).read_text(encoding="utf-8"))
        except ValueError as error:
            raise XrayImportError(f"{path} is not valid JSON: {error}") from error
        if not isinstance(content, list):
            raise XrayImportError(f"{path} is not a Cucumber JSON report (not a list).")
        features.extend(content)
    return json.dumps(features).encode()


def _log(message: str) -> None:
    print(message, flush=True)


def _search(client: XrayClient, token: str, request: ImportRequest) -> str | None:
    try:
        return client.find_execution(token, request.project, request.label)
    except TransportError as error:
        _log(f"::warning::Search for {request.label} failed ({error}).")
        return None


def _wait_for_execution(client: XrayClient, token: str, request: ImportRequest) -> str:
    deadline = client.monotonic() + POLL_DEADLINE_S
    while client.monotonic() < deadline:
        client.sleep(POLL_INTERVAL_S)
        key = _search(client, token, request)
        if key:
            return key
    raise XrayImportError(
        f"The Test Execution labelled {request.label} did not appear within "
        f"{POLL_DEADLINE_S // 60} minutes. Running the import again is safe: it skips a run "
        "that was imported in the meantime."
    )


def import_results(
    client: XrayClient, request: ImportRequest, client_id: str, client_secret: str
) -> str:
    """Imports the request's reports and returns the Test Execution's key."""
    token = client.authenticate(client_id, client_secret)
    existing = _search(client, token, request)
    if existing:
        _log(f"{request.label} was already imported as {existing}; nothing sent.")
        return existing
    body, content_type = build_body(request)
    for _ in range(RATE_LIMIT_RETRIES + 1):
        outcome = client.upload(token, request.fmt, body, content_type)
        if isinstance(outcome, Imported):
            return outcome.key
        if isinstance(outcome, Rejected):
            raise XrayImportError(f"Xray rejected the report: {outcome.message}")
        if isinstance(outcome, Unknown):
            _log(
                f"::warning::Xray did not confirm the import ({outcome.reason}). Not sending it "
                f"again; waiting for the Test Execution labelled {request.label}."
            )
            return _wait_for_execution(client, token, request)
        _log(f"Xray rate limit reached; sending again in {outcome.retry_after:.0f} s.")
        client.sleep(outcome.retry_after)
    raise XrayImportError("Xray kept answering with its rate limit (HTTP 429).")


def _parse_args(argv: Sequence[str]) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--format", required=True, choices=FORMATS)
    parser.add_argument("--results", required=True, help="Glob of the reports (** allowed)")
    parser.add_argument("--info", required=True, help="JSON file with the Test Execution fields")
    parser.add_argument("--project", required=True)
    parser.add_argument("--test-plan", required=True, dest="test_plan")
    parser.add_argument("--label", required=True, help="Label unique to this run and report")
    return parser.parse_args(argv)


def _load_request(args: argparse.Namespace, results: tuple[str, ...]) -> ImportRequest:
    for option, value in (
        ("--project", args.project),
        ("--test-plan", args.test_plan),
        ("--label", args.label),
    ):
        if not value.strip():
            raise XrayImportError(f"{option} is empty.")
    try:
        info = json.loads(Path(args.info).read_text(encoding="utf-8"))
    except (OSError, ValueError) as error:
        raise XrayImportError(f"Cannot read {args.info}: {error}") from error
    return ImportRequest(args.format, results, info, args.project, args.test_plan, args.label)


def main(
    argv: Sequence[str],
    env: Mapping[str, str],
    transport: Transport | None = None,
    sleep: Callable[[float], None] = time.sleep,
    monotonic: Callable[[], float] = time.monotonic,
) -> int:
    """Runs the import; returns the exit code."""
    args = _parse_args(argv)
    results = tuple(sorted(glob.glob(args.results, recursive=True)))
    if not results:
        _log(f"No report matches {args.results}; nothing to import.")
        return 0
    try:
        missing = [name for name in ("XRAY_CLIENT_ID", "XRAY_CLIENT_SECRET") if not env.get(name)]
        if missing:
            raise XrayImportError(f"Missing {', '.join(missing)}.")
        request = _load_request(args, results)
        client = XrayClient(
            transport or UrllibTransport(),
            env.get("XRAY_BASE_URL") or DEFAULT_BASE_URL,
            sleep,
            monotonic,
        )
        key = import_results(client, request, env["XRAY_CLIENT_ID"], env["XRAY_CLIENT_SECRET"])
    except XrayImportError as error:
        _log(f"::error::Xray import of {args.label} failed: {error}")
        return 1
    _log(f"{args.label}: {len(results)} report(s) in Test Execution {key}.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:], os.environ))
