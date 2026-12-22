# 1. Introduction

> Section 1 of the Product Specification report (RIA-16), final version (I5, 20 December 2026). The PDF is [`docs/product-specification-final.pdf`](../../product-specification-final.pdf).

## 1.1 Overview of the project

RiaRide is a shared e-bike service for tourist mobility, built for the TQS group project as a *light-mobility fleet-as-a-service* platform. The project has two aims: a working MVP, and evidence of built-in quality.

Our concrete case is tourist mobility in **Vila Ria**, a fictional coastal city. The institutional client is **Grupo Hoteleiro Marés**, with three hotels: Marés Centro, Marés Praia and Marés Salinas. The fleet operator is **RodaLeve Fleet Services**. Hotel guests buy a pass, ride between hubs at the hotels and the main tourist spots, and can follow routes suggested by the hotel group. The web UI is available in Portuguese and English.

## 1.2 Known limitations

A reservation holds a vehicle for 15 minutes; booking a vehicle for a longer period is not supported.

The 3-day pass lasts 72 hours after activation, and no pass lasts past the end of the check-out day. The overtime grace period is 0, and the overtime price and the deposit amount are configuration values.

Deployment is described in section 4.4 and the SLOs in section 4.2.

## 1.3 References and resources

- TQS 2026 group project guidelines and report template.
- Spring Boot and Spring Modulith reference documentation (spring.io/projects/spring-modulith).
- Eclipse Mosquitto (mosquitto.org) and paho-mqtt (eclipse.dev/paho) for the telemetry integration.
- Stripe test mode (docs.stripe.com/testing) for payments.
- Keycloak (keycloak.org) for authentication.
- RFC 9457, Problem Details for HTTP APIs.
- General Bikeshare Feed Specification (GBFS) v3.0 (gbfs.org), for the public feed.
- Grudin, J. and Pruitt, J. (2002). *Personas, participatory design and product development.*
