# RiaRide

[![CI](https://github.com/TQS-RiaRide/RIARide/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/TQS-RiaRide/RIARide/actions/workflows/ci.yml)
[![E2E](https://github.com/TQS-RiaRide/RIARide/actions/workflows/e2e.yml/badge.svg?branch=main)](https://github.com/TQS-RiaRide/RIARide/actions/workflows/e2e.yml)
[![Quality gate](https://sonarcloud.io/api/project_badges/measure?project=TQS-RiaRide_RIARide&metric=alert_status)](https://sonarcloud.io/project/overview?id=TQS-RiaRide_RIARide)
[![Coverage](https://sonarcloud.io/api/project_badges/measure?project=TQS-RiaRide_RIARide&metric=coverage)](https://sonarcloud.io/project/overview?id=TQS-RiaRide_RIARide)
[![Duplicated lines](https://sonarcloud.io/api/project_badges/measure?project=TQS-RiaRide_RIARide&metric=duplicated_lines_density)](https://sonarcloud.io/project/overview?id=TQS-RiaRide_RIARide)
[![Reliability rating](https://sonarcloud.io/api/project_badges/measure?project=TQS-RiaRide_RIARide&metric=reliability_rating)](https://sonarcloud.io/project/overview?id=TQS-RiaRide_RIARide)
[![Security rating](https://sonarcloud.io/api/project_badges/measure?project=TQS-RiaRide_RIARide&metric=security_rating)](https://sonarcloud.io/project/overview?id=TQS-RiaRide_RIARide)
[![Maintainability rating](https://sonarcloud.io/api/project_badges/measure?project=TQS-RiaRide_RIARide&metric=sqale_rating)](https://sonarcloud.io/project/overview?id=TQS-RiaRide_RIARide)
[![Bugs](https://sonarcloud.io/api/project_badges/measure?project=TQS-RiaRide_RIARide&metric=bugs)](https://sonarcloud.io/project/overview?id=TQS-RiaRide_RIARide)
[![Vulnerabilities](https://sonarcloud.io/api/project_badges/measure?project=TQS-RiaRide_RIARide&metric=vulnerabilities)](https://sonarcloud.io/project/overview?id=TQS-RiaRide_RIARide)
[![Code smells](https://sonarcloud.io/api/project_badges/measure?project=TQS-RiaRide_RIARide&metric=code_smells)](https://sonarcloud.io/project/overview?id=TQS-RiaRide_RIARide)

## Project abstract

**RiaRide** is a shared e-bike platform for tourist mobility, a variant of the *fleet-as-a-service* model. It is an educational project for the Software Testing and Quality (TQS) course, in the 3rd year of the Bachelor's in Computer Engineering.

**Concretization: tourist mobility in Vila Ria**

- **City:** Vila Ria, a fictional coastal tourist city.
- **Client:** Grupo Hoteleiro Marés, a hotel group with three hotels in Vila Ria (Marés Centro, Marés Praia and Marés Salinas). It defines the passes, prices, rules of use, hub capacity and suggested routes.
- **Operator:** RodaLeve Fleet Services, which supplies the e-bikes and handles maintenance, redistribution and battery management.
- **Users:** hotel guests, registered with an email, a password and the stay code generated at check-in. They buy a 1-day pass or a stay pass and, while the pass is valid, make several trips between hubs. They can follow suggested routes, such as *Marés Centro → Praia → Salinas → Marés Centro*.
- **Languages:** Portuguese and English.

## Project team

| Name | Role |
|---|---|
| Maria Mané | Team Coordinator |
| Tomás Xavier | DevOps Master |
| Martim Gil | QA Engineer |
| Inês Lourenço | Product Owner |

## Project bookmarks

- [Backlog (Jira)](https://riaride.atlassian.net/jira/software/projects/RIA/boards/1)
- [Test coverage dashboard (Xray, in Jira)](https://riaride.atlassian.net/jira/dashboards/10001): coverage, stories per sprint, test plans and test executions; Jira login required
- [Deployed application (staging)](https://deti-tqs-10.ua.pt:8443): university VM, reachable from the university network or the VPN; self-signed certificate (the browser warns once), see [infra/deploy/README.md](infra/deploy/README.md). Production is deployed from release tags (since `v0.4.2`)
- [CI pipeline (GitHub Actions)](https://github.com/TQS-RiaRide/RIARide/actions/workflows/ci.yml)
- [API documentation](docs/reports/product-specification/05-api.md): endpoints, roles and stories; Swagger UI at `/api/v1/swagger-ui.html` and the OpenAPI document at `/api/v1/docs` (also deployed, at the public address, since the frontend forwards `/api/v1/`) on a running backend
- [Quality and coverage dashboard (SonarQube Cloud)](https://sonarcloud.io/project/overview?id=TQS-RiaRide_RIARide)
- [Grafana dashboards and SLO alerts (staging)](https://deti-tqs-10.ua.pt:8443/grafana/): login required ([infra/deploy/README.md](infra/deploy/README.md#monitoring))
