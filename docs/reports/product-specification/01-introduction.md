# 1. Introduction

> Section 1 of the Product Specification report (RIA-16), final version (I5, 20 December 2026). The PDF is [`docs/product-specification-final.pdf`](../../product-specification-final.pdf).

## 1.1 Overview of the project

RiaRide is a shared e-bike service for tourist mobility, built for the TQS group project as a *light-mobility fleet-as-a-service* platform. The project has two aims: a working MVP, and evidence that quality was built in from the start.

Our concretization is tourist mobility in **Vila Ria**, a fictional coastal city. The institutional client is **Grupo Hoteleiro Marés**, with three hotels: Marés Centro, Marés Praia and Marés Salinas. The fleet operator is **RodaLeve Fleet Services**. Hotel guests buy a pass, ride between hubs at the hotels and the main tourist spots, and can follow routes suggested by the hotel group. The web UI is available in Portuguese and English.

## 1.2 Known limitations

This is the final version of the report, at the end of iteration I5 (20 December 2026). Every story of the required MVP is merged into `dev`, and I5 added further stories (section 2.3). The limitations below are what was planned and not delivered, or delivered only in part.

**Open questions with the Product Owner.** These are tracked in section 13 of the [architecture proposal](../../architecture/README.md#13-risks-and-open-questions):

- Booking a vehicle for a period: a reservation still holds a vehicle for 15 minutes only.
- The duration of the 3-day pass, whether 1-day and 3-day passes also end at check-out, the overtime grace period (configured as 0 until it is confirmed), the overtime price and the deposit amount.
- The rules added in I5 still wait for the Product Owner's approval: the allowed vehicle types per hotel (BR14, RIA-3823), and the link of a maintenance ticket to the guest who last used the bike, with a 24-hour window, which keeps the whole deposit held while the ticket is open (RIA-114).

**Deployment.** Both environments run on the university VM. Staging (`https://deti-tqs-10.ua.pt:8443`) is deployed automatically after each green commit on `main`: the runs of 13 to 18 December failed at the staging step, and the first one to pass was on 20 December ([Publish run 50566767125](https://github.com/TQS-RiaRide/RIARide/actions/runs/50566767125)). The fixes for the last failure (the Loki healthcheck, #320, and the Alloy access to the Docker socket proxy, #343) reached `main` with that run. Production (`https://deti-tqs-10.ua.pt`) was first deployed on 20 December, from the release tag `v0.4.2` and after its approval ([Release run 50616830968](https://github.com/TQS-RiaRide/RIARide/actions/runs/50616830968)). The release then stopped staging to free memory, as ADR 0011 describes, and staging was started again with the `Deploy` workflow ([run 50641238067](https://github.com/TQS-RiaRide/RIARide/actions/runs/50641238067)). Production runs without monitoring. One monitoring stack for both environments (RIA-175) was merged into `main` on 20 December ([#354](https://github.com/TQS-RiaRide/RIARide/pull/354)); it watches production from its next release (section 4.4).

**SLOs.** The k6 test of booking and starting a trip (RIA-126) met SLO1 and SLO2 in local runs on 12 December. The run against staging has not completed: the `Load` runs of 20 December failed while seeding the test data, before k6 started (runs [50621817519](https://github.com/TQS-RiaRide/RIARide/actions/runs/50621817519) and [50636229823](https://github.com/TQS-RiaRide/RIARide/actions/runs/50636229823)). The stress and soak scenarios are written but not run. SLO3 has not been measured, and SLO4 is monitored on staging but no weekly figure has been recorded (section 4.2).

**Known defects.** The bugs found in the last exploratory sessions and still open at the final tag are listed in Jira (for example RIA-1126, RIA-3831 to RIA-3834 and RIA-3880 to RIA-3883). None of them blocks the core flow.

## 1.3 References and resources

- TQS 2026 group project guidelines and report template.
- Spring Boot and [Spring Modulith](https://spring.io/projects/spring-modulith) reference documentation.
- [Eclipse Mosquitto](https://mosquitto.org/) and [paho-mqtt](https://eclipse.dev/paho/) for the telemetry integration.
- [Stripe test mode](https://docs.stripe.com/testing) for payments.
- [Keycloak](https://www.keycloak.org/) for authentication.
- [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) Problem Details for HTTP APIs.
- [General Bikeshare Feed Specification (GBFS) v3.0](https://gbfs.org/), for the public feed.
- Grudin, J. and Pruitt, J. (2002). *Personas, participatory design and product development.*
