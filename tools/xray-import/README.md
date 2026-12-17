# Xray import

Imports the CI test reports into Xray Cloud, one Test Execution per report kind and CI run (QA Manual, section 2.3). The [`Xray import`](../../.github/workflows/xray-import.yml) and [`E2E`](../../.github/workflows/e2e.yml) workflows run it.

## Why not `mikepenz/xray-action`

Xray Cloud processes imports one after another. While a large import still runs, its gateway answers 504, or closes the connection, after about three minutes, and the import then finishes anyway. The action sent the report again on such an answer, up to three times even with `importRetryLimit: "0"` (`Number("0") || 2`). Each send became another Test Execution and lengthened Xray's queue, so later imports, even small ones, timed out too.

## What the script does

1. Authenticates with `XRAY_CLIENT_ID` and `XRAY_CLIENT_SECRET` (retried: it creates nothing).
2. Looks for a Test Execution with the run's label (`--label`, for example `ci-run-123-backend`). If one exists, the report was already imported, and nothing is sent.
3. Sends the reports once, merged into one request, to Xray's multipart import endpoint, with the Test Execution's fields (`--info`), the label and the Test Plan (`--test-plan`).
4. On a clear answer it stops: the new key, or Xray's error message (for example a requirement key that is not a story), which fails the step. Only on 429 (rate limit, nothing processed) does it send again, after `Retry-After`.
5. On an unclear answer (5xx, a gateway's HTML page, a reset or a timeout) it does not send again: it searches for the label every 30 s for up to 30 minutes, and fails only if the Test Execution never appears. Running it again is then safe, because of step 2.

No report matching `--results` is not an error: the step prints so and succeeds.

## Usage

Python 3.12 or later, standard library only. From the repository root:

```bash
XRAY_CLIENT_ID=... XRAY_CLIENT_SECRET=... python tools/xray-import/xray_import.py \
  --format junit --results 'reports/**/xray-reports/TEST-junit-jupiter-*.xml' \
  --info xray/backend.json --project RIA --test-plan RIA-1105 --label ci-run-123-backend
```

| Option | Meaning |
|---|---|
| `--format` | `junit` (files merged into one `<testsuites>`) or `cucumber` (features merged into one list) |
| `--results` | Glob of the reports; `**` matches any depth |
| `--info` | JSON file with the Test Execution's `fields` (summary, description, labels) |
| `--project` | Jira project key of the Test Execution and of the Tests it creates |
| `--test-plan` | Test Plan the Test Execution is added to |
| `--label` | Label unique to the CI run and report kind; it makes the import idempotent |

`XRAY_BASE_URL` overrides the Xray Cloud address (default `https://xray.cloud.getxray.app`).

## Development

From this directory, in a virtual environment:

```bash
pip install -r requirements-dev.txt
ruff check . && ruff format --check .
python -m pytest --cov
```

After changing `requirements-dev.in`, regenerate the hashed file:

```bash
pip-compile --generate-hashes --allow-unsafe -o requirements-dev.txt requirements-dev.in
```
