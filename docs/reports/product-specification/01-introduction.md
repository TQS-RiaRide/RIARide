# 1. Introduction

> Draft for section 1 of the Product Specification report (RIA-16).

## 1.1 Overview of the project

RiaRide is a shared e-bike service for tourist mobility, built for the TQS group project as a *light-mobility fleet-as-a-service* platform. The project has two aims: a working MVP, and evidence that quality was built in from the start.

Our concretization is tourist mobility in **Vila Ria**, a fictional coastal city. The institutional client is **Grupo Hoteleiro Marés**, with three hotels: Marés Centro, Marés Praia and Marés Salinas. The fleet operator is **RodaLeve Fleet Services**. Hotel guests buy a pass, ride between hubs at the hotels and the main tourist spots, and can follow routes suggested by the hotel group. The web UI is available in Portuguese and English.

## 1.2 Known limitations

This is the iteration I4 version. The following questions are still open with the Product Owner and are tracked in section 13 of the [architecture proposal](../../architecture/README.md#13-risks-and-open-questions):

- Booking a vehicle for a period: a reservation currently holds a vehicle for 15 min only.
- Restricting who may use which vehicles, as a rule of use.
- Problem reports by guests: a guest reports a problem with the bike of their trip in progress or just ended (`POST /api/v1/trips/{id}/problem`, RIA-133); a report for a bike the guest has not ridden is not possible, by design, so nobody can take another guest's bike out of service.
- The duration of the 3-day pass, whether 1-day and 3-day passes also end at check-out, the overtime grace period (configured as 0 until it is confirmed), the overtime price and the deposit amount.

At the end of I4, these parts of the MVP are not delivered yet; they are planned for I5:

- The fleet dashboard of the operator (6.4, RIA-120) and the Prometheus and Grafana side of the technical metrics (8.4, RIA-123) were merged on 12 December, in I5.
- Staging runs on the university VM and has been deployed by hand with the `Deploy` workflow; the automatic deploy after `Publish` failed in its first runs, and production has not been deployed yet (the `release` run of the tag `iter4` failed). QA Manual rows D3 to D5 hold the run links.
- No SLO has been measured (section 4.2): the k6 load test of booking and starting a trip (RIA-126) is not written, and the SLO alerts (RIA-143) were merged in #282; Prometheus and Grafana for the technical metrics run only in the local stack (RIA-123).
- A deposit is withheld when a technician attributes damage on a maintenance ticket linked to the guest's trip and pass (RIA-114); while a linked ticket is open, deposit settlement waits until the ticket closes.

This section will be reviewed at the end of the project to list features that were planned but not delivered.

## 1.3 References and resources

- TQS 2026 group project guidelines and report template.
- Spring Boot and [Spring Modulith](https://spring.io/projects/spring-modulith) reference documentation.
- [Eclipse Mosquitto](https://mosquitto.org/) and [paho-mqtt](https://eclipse.dev/paho/) for the telemetry integration.
- [Stripe test mode](https://docs.stripe.com/testing) for payments.
- [Keycloak](https://www.keycloak.org/) for authentication.
- [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) Problem Details for HTTP APIs.
- Grudin, J. and Pruitt, J. (2002). *Personas, participatory design and product development.*
