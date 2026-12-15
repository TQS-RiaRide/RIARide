# RIA-143: an SLO alert fired and emailed in the local stack

Evidence for QA Manual practice D6 (section 4.3): the Grafana alert rules on the SLOs, provisioned from the repository, stay quiet while the platform runs normally, fire when an SLO is broken, email the team, and resolve. This run used the local Compose stack. The same check on staging is still to be recorded (`ria-143-alert-staging.md`).

> **Recorded with the first version of the stopped-telemetry rule.** This run used `slo3-telemetry-stopped` as it was at commit `c855f2c2`: the latest reading older than 60 s, for 1 minute. The branch review then found that this rule stays silent after a backend restart that receives no reading, because the gauge starts at 0. So the rule now counts the readings received: no reading in 2 minutes, for 1 minute, titled *SLO3: no telemetry reading for 2 minutes* (commit `fd479020`). Its promtool tests cover both cases. This local run has not been repeated with the new rule; the staging record will use it.

- **Date:** 15 December 2026, 01:51 to 02:11 UTC.
- **Code:** branch `feat/RIA-143-slo-alerts` at commit `c855f2c2`, with the backend image built from it.
- **Stack:** `infra/compose.yaml` with the `app`, `sim` and `monitoring` profiles and the `demo` Spring profile. It ran as its own Compose project (`-p riaride-alerts`) with fresh volumes, because the developer's local database held migrations from another branch.
- **Mail:** a Mailpit container on the stack's network caught the email, with `SMTP_HOST=mailpit:1025`, `SMTP_FROM=alerts@riaride.test` and `ALERT_EMAIL_TO=team@riaride.test`, all synthetic. These were passed through a separate env file (`--env-file infra/.env --env-file <extra>`), so the developer's `infra/.env` stayed untouched. `infra/README.md` ("SLO alerts") puts the same settings in `infra/.env`.

The record is the output of Grafana's rule API (`/api/prometheus/grafana/api/v1/rules`), Prometheus' query API and Mailpit's message API. There are no screenshots: the run had no browser.

## 1. Quiet while the platform runs normally

Once the stack was up, Prometheus had the new meters:

| Query | Value |
|---|---|
| `max(riaride_trips_active)` | 0 (the demo data has past trips only) |
| `max(riaride_reservations_active)` | 0 |
| `max(riaride_telemetry_lag_seconds)` | 0.28 s |
| `histogram_quantile(0.95, sum by (le) (rate(riaride_telemetry_reading_lag_seconds_bucket[5m])))` | 0.39 s |
| `max(up{job="riaride-backend"})` | 1 (the second target, a backend run from the IDE, is down) |
| `max(riaride_health_up{component="backend"})` | 1 |

The five rules of the folder *RiaRide SLOs* were read every 30 s for 10 minutes (01:52 to 02:02 UTC). All 20 samples had every rule `inactive` (Normal), with health `ok`: none was pending, firing, NoData or in error. This includes SLO1 and SLO2, which had no bookings, starts or errors to measure.

## 2. Telemetry stops: SLO3 fires and the team is emailed

The simulator was stopped with `docker stop riaride-alerts-simulator-1`. The rule is *SLO3: no telemetry reading for over a minute* (`slo3-telemetry-stopped`): the latest reading is over 60 s old, for 1 minute.

| UTC | Event | Rule state | Latest reading's age |
|---|---|---|---|
| 02:02:24 | Simulator stopped | inactive | 0.1 s |
| 02:04:10 | Over 60 s without a reading | pending | 107.6 s |
| 02:05:00 | The rule observed it held for 1 minute | firing | |
| 02:05:36 | Email sent (the policy's 30 s group wait) | firing | 197.6 s |
| 02:05:40 | Simulator started again | firing | |
| 02:06:10 | Readings back | inactive | |
| 02:10:36 | Resolved email sent | inactive | |

The resolved email came about 4.5 minutes after the rule resolved: the notification policy sends a group's changes at most every 5 minutes (`group_interval`).

The two emails in Mailpit:

| Sent (UTC) | From | To | Subject |
|---|---|---|---|
| 02:05:36 | `alerts@riaride.test` | `team@riaride.test` | `[FIRING:1] SLO3: no telemetry reading for over a minute SLO3 (RiaRide SLOs)` |
| 02:10:36 | `alerts@riaride.test` | `team@riaride.test` | `[RESOLVED] SLO3: no telemetry reading for over a minute SLO3 (RiaRide SLOs)` |

The firing email, as Grafana wrote it (links shortened):

```text
*1 firing* alert instance
Grouped by: alertname=SLO3: no telemetry reading for over a minute slo=SLO3
*SLO3: no telemetry reading for over a minute*
*Summary*      SLO3: no telemetry reading for over a minute
*Description*  The latest telemetry reading is over 60 s old, for a minute; the simulator reports
               every 5 s, so the feed has stopped. Check the simulator, the MQTT broker and the
               backend's MQTT health on the RiaRide deployment dashboard.
*Values*       A=152.63 C=1
*Labels*       alertname=SLO3: no telemetry reading for over a minute, grafana_folder=RiaRide SLOs, slo=SLO3
Observed 36s before this notification was delivered, at 2026-12-15 02:05:00 +0000 UTC
Sent by Grafana v13.4.0
```

## Repeat it

Follow `infra/README.md`, "SLO alerts (RIA-143)". The automated checks of the same rules are `infra/monitoring/alerting-tests/run.sh` (promtool) and `check-grafana-provisioning.sh`, which run in the *Infra lint* workflow.
