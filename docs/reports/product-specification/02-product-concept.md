# 2. Product concept and requirements

> Section 2.1 of the Product Specification report (RIA-16), final version (I5, 20 December 2026). The PDF is [`docs/product-specification-final.pdf`](../../product-specification-final.pdf).

## 2.1 Vision statement

Tourists in Vila Ria want to explore the coast, the salt pans and the old town without a car, but short trips are awkward: taxis are expensive, buses are infrequent, and running a fleet is not a hotel’s business. Grupo Hoteleiro Marés wants to offer mobility as part of the stay without operating it.

RiaRide connects the three parties. At check-in, the hotel registers the stay and the system generates a **stay code**. With that code, the guest creates an account and buys a **1-day pass**, a **3-day pass** or a **stay pass**, at one base price for the whole hotel chain. The pass is activated on the first trip, and while it is valid the guest can make as many trips as they want, picking up and returning e-bikes at any hub in the network. RodaLeve keeps the fleet available: it registers vehicles and hubs, follows their state from telemetry, and repairs faults within the SLA. The hotel group sets prices and rules of use, publishes suggested routes that start and end at a hotel, and follows KPIs.

Unlike public bike-sharing schemes, RiaRide is tied to a hotel stay: only guests with an active stay can ride, the stay pass follows the stay dates, and the hotel group, not the city, sets the rules. The concept was developed by the team; the Product Owner represents the client and operator perspectives.

The personas and scenarios are in [section 2.2](02-personas-and-scenarios.md), and the user stories by iteration in [section 2.3](02-roadmap-and-priorities.md).
