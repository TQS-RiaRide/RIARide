# ADR 0015: Centralized logs with Loki and Grafana Alloy

**Status:** proposed  
**Date:** 2026-12-12

## Context

RIA-175 asks for a deployment dashboard and searchable centralized logs, so that when a request fails the team can find what happened from the logs. The metrics side is already decided in section 11: Actuator and Micrometer in the Prometheus format, scraped by Prometheus and shown in Grafana. The logs need a store, a collector and a way to go from an error answer to its log lines.

The stack runs on one university VM shared by staging and production, each estimated at about 4 GB (risk in section 13 of the architecture), with PostgreSQL, Keycloak, Mosquitto, the backend, the frontend and the simulator.

## Decision

- **Store:** Grafana Loki, one process with its data on a Compose volume, kept for 7 days.
- **Collector:** Grafana Alloy, which reads the logs of the Compose project's containers from Docker (read-only socket) and labels them with their Compose service. No change is needed to how the containers log.
- **Format:** the backend logs one JSON object per line in the Elastic Common Schema (`LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs`, built into Spring Boot). Alloy turns the level into a label and the `traceId` into structured metadata.
- **Correlation:** Micrometer Tracing (Brave bridge) gives every request a trace id, puts it on every log line of that request and in every RFC 9457 problem detail (`traceId`). Spans are not exported: the id is for the logs.
- **Viewing:** Grafana, the tool already chosen for the metrics, with Prometheus and Loki as provisioned data sources and the "RiaRide deployment" dashboard versioned in `infra/monitoring/grafana/`.
- **Scope:** the `monitoring` Compose profile. Locally it is optional; on the VM it runs once, as its own Compose project (`riaride-monitoring`, `compose.monitoring.yaml`) deployed with staging, and watches both staging and production: Prometheus scrapes both backends and Alloy collects the logs of both stacks over one Docker network per environment (only Prometheus and Grafana are on both, so staging and production never share a network), labelling every series and log stream with `environment` (a single Grafana, so one place and one account for both; it reuses the data volumes the staging-only monitoring created). This replaces the first decision, one set per stack, which left production without monitoring because the VM could not hold two sets. The memory is capped (Prometheus 192 MB with 7 days of retention, Loki 256 MB, Alloy 128 MB, Grafana 192 MB, and a `docker-socket-proxy` that alone mounts the Docker socket and allows only GET on containers), no published port, and Grafana under `/grafana/` behind the edge proxy with its own login (anonymous access off). Their real memory on the VM is still to be measured and recorded in section 13.

## Alternatives considered

- **ELK (Elasticsearch, Logstash or Beats, Kibana):** full-text indexes and a powerful search, but Elasticsearch alone wants about 1 to 2 GB of heap, and Kibana is a second UI next to Grafana. Loki indexes only labels, which is enough for searches by service, level and trace id, and fits in a few hundred MB.
- **OpenSearch:** the same trade-off as ELK.
- **Promtail instead of Alloy:** Promtail is deprecated in favour of Alloy, which also reads Docker logs.
- **Docker's Loki logging driver:** needs a plugin installed on every Docker host and changes the logging of every container; Alloy needs nothing on the host but the socket.
- **Exporting traces (Zipkin, Tempo):** would show where a request spent its time, but adds another service and store; the story asks only for logs linked by trace id.

## Consequences

- An error answer's `traceId` finds the request's log lines, with the exception, in one search.
- Log lines must stay free of personal data (QA Manual 3.4), since they now leave the container into a store kept for a week.
- The backend's logs are JSON in the containers, and plain text with the trace id in the IDE and the tests.
- Four more containers when the profile is on; their memory is recorded in section 13.
