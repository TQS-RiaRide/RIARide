@RIA-118
Feature: See trips and costs
  As a hotel guest, I want to see my trips and what I paid,
  so that there are no surprises.

  The guest's trips page reads GET /api/v1/trips, newest first, and lists each trip's overtime
  with the charges (TripsPage). Overtime is charged in 15-minute blocks after 3 hours (BR7).

  Background:
    Given a hub "Marés Centro" with these bikes:
      | code   | status    | battery |
      | EB-301 | available | 80      |
      | EB-302 | available | 80      |
    And a hub "Marés Praia" with capacity 10 and 7 bikes docked
    And a guest "Rita Almeida" with an active stay at "Marés Centro" is logged in
    And the guest has a valid "stay" pass
    And the guest's pass was bought with a card saved for off-session charges
    And the payment sandbox accepts off-session charges

  @BR7
  Scenario: A guest with two trips, one of them with overtime, sees both trips and the overtime amount
    Given the guest has a trip in progress with bike "EB-301"
    And the trip has lasted 0 h 40 min
    And the guest ends the trip at hub "Marés Praia"
    And the guest has a trip in progress with bike "EB-302"
    And the trip has lasted 3 h 20 min
    And the guest ends the trip at hub "Marés Praia"
    When the guest lists their trips
    Then the response status is 200
    And the guest sees 2 trips, the newest with bike "EB-302" and 2 blocks of overtime, 4.00 EUR, charged
    And the trip with bike "EB-301" has no overtime

  # Bug RIA-1140: a pass that closed stays in the guest's history, with what happened to its
  # deposit (BR5).
  @BR5
  Scenario: A guest still sees a pass that closed, with its deposit refunded
    Given the guest has a trip in progress with bike "EB-301"
    And the trip has lasted 1 h 0 min
    And the guest ends the trip at hub "Marés Praia"
    And the payment sandbox accepts refunds
    And it is "3 December 2026, 00:05" in Vila Ria
    And the job that closes ended passes runs
    And the deposits of the passes that ended are settled
    When the guest lists their passes
    Then the response status is 200
    And the guest sees a closed "stay" pass with a deposit of 50.00 EUR, 50.00 EUR of it refunded
