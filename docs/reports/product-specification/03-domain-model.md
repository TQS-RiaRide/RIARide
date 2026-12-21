# 3. Domain model

> Section 3 of the Product Specification report (RIA-16), final version (I5, 20 December 2026). The PDF is [`docs/product-specification-final.pdf`](../../product-specification-final.pdf). The [architecture proposal](../../architecture/README.md) is the source of truth; this section condenses its sections 5, 6 and 8.

## 3.1 Conceptual model

![Domain model](../../architecture/diagrams/10-domain-model.drawio.svg)

The class diagram shows the business concepts of RiaRide and how they relate, independent of database tables. The border color of each class shows the backend module that owns it.

| Module | Concepts | Role in the domain |
|---|---|---|
| accounts | Hotel, Stay, Guest | At check-in, the hotel registers a stay, which yields a stay code. A guest registers with that code; a returning guest adds the code of a new stay to the same account, once the previous stay has ended. A hotel manager can check a guest out early or cancel a stay that has not started. |
| passes | PassPrice, Pass, UsageRule | A guest buys a pass at the chain’s base price. The pass copies the price and deposit at purchase, so later price changes do not affect it. The deposit is refunded when the pass ends, unless a maintenance ticket linked to it is still open; unpaid overtime is taken from it, and damage attributed to the guest withholds it. UsageRule holds the thresholds the hotel manager configures and, per hotel, the vehicle types its guests may use (BR14). |
| payments | Payment | The purchase, the deposit refund and any overtime charge of a pass. |
| trips | Reservation, Trip | A reservation holds a vehicle. It can lead to several trips, because a trip that fails to start leaves the reservation active until it expires. A guest can report a problem with the bike of their trip, once per trip. |
| fleet | Hub, Vehicle | Hubs at hotels and tourist spots, each with a capacity and a position. Vehicles, e-bikes and e-scooters, keep their latest telemetry state. An operator can move a docked vehicle to another hub. |
| maintenance | MaintenanceTicket | One ticket per reported fault, opened by an operator, by telemetry or by the guest of the trip, with an SLA deadline and an optional technician. A ticket is linked to the trip and pass of the guest who last used the bike, and its technician can attribute the damage to that guest. A battery ticket can be closed by recording a battery swap. |
| telemetry | TelemetryEvent | Events from the simulator, ignored when a messageId repeats. Telemetry older than the vehicle’s last state is also ignored; fault events never are. |
| backoffice | SuggestedRoute, RouteStop | Routes published by the hotel group: an ordered list of hubs that starts and ends at a hotel. |

Operator, technician, hotel manager and admin are not domain classes. They exist only as roles in the identity provider.

The rules with the highest concurrency risk are enforced by the database:

- A pass has at most one trip in progress.
- A pass has at most one active reservation.
- A vehicle has at most one active reservation.
- A reported fault opens at most one ticket.

A trip ends only at a hub with a free slot. This is not a database constraint: the hub row is locked, its occupancy checked and the trip ended in one transaction, so it needs its own concurrency integration tests.

## 3.2 Business rules

The rules below are the constraints and calculations the product enforces, whatever the interface. Each rule has an ID that is used as a tag in the Gherkin scenarios (for example, @BR7) and in Xray, so that every rule can be traced to its tests. Story numbers refer to section 2.3.

| ID | Rule | Parameters and boundaries |
|---|---|---|
| BR1 | Only a guest with an active stay can register and book | The stay code is accepted from check-in until check-out; refused before check-in and after check-out |
| BR2 | There are three pass types: 1-day, 3-day and stay | 1-day pass: valid for 24 h after activation; 3-day pass: 72 h after activation (to confirm); stay pass: valid until check-out |
| BR3 | One base price per pass type is used by all the hotels in the chain | A price change applies only to new purchases; a pass keeps the price it was bought at |
| BR4 | A pass is activated on its first trip, not at purchase | Validity starts when the unlock of the first trip is confirmed; if the unlock is not confirmed within 30 s, the trip fails and the pass stays inactive |
| BR5 | The deposit is charged at purchase and refunded at the end of the pass if there are no problems | Not refunded while a trip is in progress or a maintenance ticket linked to the pass is open. Unpaid overtime is taken from it. Withheld in full when the technician attributes the damage on a linked ticket to the guest; a deposit already settled cannot be withheld (409) |
| BR6 | Each pass can have only one vehicle in use at a time | A second trip while one is in progress is refused |
| BR7 | The maximum trip duration is 3 h, or the value a hotel manager sets as a rule of use; beyond it, overtime is charged for each started 15-minute block | 3 h 00 min → 0 blocks; 3 h 01 min → 1 block; 3 h 15 min → 1 block; 3 h 16 min → 2 blocks |
| BR8 | If the pass expires during a trip, the trip continues, and the time after expiry is charged as overtime | Same 15-minute blocks as BR7. Example: pass expires at 15:00, trip ends at 15:30 → 2 blocks |
| BR9 | The stay pass ends at check-out; if the bike has not been returned, the extra time is charged as overtime | Same 15-minute blocks as BR7. The stay ends at midnight after the check-out day. Example: check-out on 2 December, the stay pass ends at 00:00 on 3 December, trip ends at 00:20 → 2 blocks. An early check-out by the hotel makes that day the check-out day |
| BR10 | A trip can only end at a hub with a free slot; each hub’s capacity is set by the client | Parked bikes < capacity: accepted; parked bikes = capacity: refused, and the nearest hubs with a free slot are listed |
| BR11 | A bike can be booked in advance and is held for 15 minutes | Trip started at 14 min 59 s: accepted; at 15 min 00 s: the reservation expires and the bike becomes available |
| BR12 | A vehicle with battery below 20 % cannot be booked, nor started from a booking made when its battery was higher; the battery level comes from telemetry | 19 %: refused; 20 %: accepted |
| BR13 | A trip whose unlock is not confirmed by telemetry in time fails | Unlock confirmed within 30 s: the trip starts; not confirmed within 30 s: the trip fails, the pass stays inactive and the bike stays reserved until the booking expires (BR11) |
| BR14 | Each hotel defines which vehicle types (E_BIKE, E_SCOOTER) its guests may book and ride; at least one type must be allowed | Disallowed type on booking or start: 409; empty allowed set: 400. Applied by the guest’s stay hotel |

All payments (pass, deposit and overtime) are made by the guest. Invoicing the hotel group is out of scope.

## 3.3 Special lifecycles

![Vehicle lifecycle](../../architecture/diagrams/08-vehicle-lifecycle.drawio.svg)

| From | To | Trigger |
|---|---|---|
| available | reserved | A guest books the vehicle, and its battery is at least 20 % |
| reserved | available | The 15-minute hold expires, or the guest cancels |
| reserved | in use | Telemetry confirms the unlock |
| in use | available | The trip ends at a hub with a free slot |
| in use | maintenance | The trip ends after a fault was reported during it |
| available | maintenance | A fault is reported, or the operator deactivates the vehicle |
| reserved | maintenance | A fault is reported; the reservation is cancelled |
| maintenance | available | The ticket is resolved, unless the operator deactivated the vehicle, or the operator activates it |
| available or maintenance | retired | The operator retires the vehicle; it never returns to service |

A battery below 20 % blocks booking without changing the status. A vehicle in use cannot be retired. An operator can also move an available or maintenance vehicle to another hub with a free slot; its status does not change. When a fault is reported during a trip, the trip continues: the vehicle is flagged maintenancePending and moves to maintenance when the trip ends.
