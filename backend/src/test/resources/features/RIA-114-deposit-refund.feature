@RIA-114
Feature: Deposit refund
  As a hotel guest, I want my deposit back at the end of my pass,
  so that I only pay for what I used.

  The stay pass below ends at midnight after the check-out on 2 December (BR9). The deposit is
  refunded once the pass is closed and every trip of it is settled: its overtime charged, or left
  unpaid and taken from the deposit (Product Owner, 3 December). The deposit is 50.00 EUR.

  Background:
    Given a hub "Marés Centro" with an available bike "EB-301" with 80 % battery
    And a guest "Rita Almeida" with an active stay at "Marés Centro" is logged in
    And the guest has a valid "stay" pass
    And the guest's pass was bought with a card saved for off-session charges
    And the guest has a trip in progress with bike "EB-301"
    And a hub "Marés Praia" with capacity 10 and 9 bikes docked
    And the payment sandbox accepts refunds

  @BR5
  Scenario: The deposit is refunded when a pass with no trip in progress and no unpaid overtime ends
    Given the trip has lasted 1 h 0 min
    And the guest ends the trip at hub "Marés Praia"
    And it is "3 December 2026, 00:05" in Vila Ria
    And the job that closes ended passes runs
    When the deposits of the passes that ended are settled
    Then the payment sandbox refunds 50.00 EUR of the deposit
    And the guest's deposit is refunded

  @BR5 @BR7
  Scenario: Overtime left unpaid is taken from the deposit and the rest is refunded
    Given the payment sandbox is down
    And the trip has lasted 3 h 20 min
    And the guest ends the trip at hub "Marés Praia"
    And the overtime charge is retried until its last attempt fails
    And it is "3 December 2026, 00:05" in Vila Ria
    And the job that closes ended passes runs
    When the deposits of the passes that ended are settled
    Then the payment sandbox refunds 46.00 EUR of the deposit
    And the guest's deposit is refunded

  # A trip is settled once its overtime is charged or left unpaid (architecture, section 5).
  @BR5
  Scenario: The deposit is not refunded while an overtime charge is still being made
    Given the payment sandbox is down
    And the trip has lasted 3 h 20 min
    And the guest ends the trip at hub "Marés Praia"
    And no overtime has been charged yet
    And it is "3 December 2026, 00:05" in Vila Ria
    And the job that closes ended passes runs
    When the deposits of the passes that ended are settled
    Then no deposit is refunded
    And the guest's pass is closed, with its deposit still held

  # A ticket opened for the bike the guest has just returned is linked to the guest's pass; its
  # technician may attribute the damage to the guest (architecture, section 5).
  @BR5
  Scenario: The deposit is withheld when damage is attributed to the guest
    Given the trip has lasted 1 h 0 min
    And the guest ends the trip at hub "Marés Praia"
    And a technician attributes damage to bike "EB-301" to the guest
    And it is "3 December 2026, 00:05" in Vila Ria
    And the job that closes ended passes runs
    When the deposits of the passes that ended are settled
    Then no deposit is refunded
    And the guest's deposit is withheld

  @BR5
  Scenario: The deposit is not refunded while a ticket for the guest's bike is still open
    Given the trip has lasted 1 h 0 min
    And the guest ends the trip at hub "Marés Praia"
    And the operator opens a ticket for bike "EB-301" with the fault "Bent frame"
    And it is "3 December 2026, 00:05" in Vila Ria
    And the job that closes ended passes runs
    When the deposits of the passes that ended are settled
    Then no deposit is refunded
    And the guest's pass is closed, with its deposit still held

  @BR5
  Scenario: The deposit is refunded once the ticket is closed with no damage attributed
    Given the trip has lasted 1 h 0 min
    And the guest ends the trip at hub "Marés Praia"
    And the operator opens a ticket for bike "EB-301" with the fault "Worn brake pads"
    And the ticket for bike "EB-301" is assigned to technician "Bruno Costa"
    And technician "Bruno Costa" has closed the ticket for bike "EB-301"
    And it is "3 December 2026, 00:05" in Vila Ria
    And the job that closes ended passes runs
    When the deposits of the passes that ended are settled
    Then the payment sandbox refunds 50.00 EUR of the deposit
    And the guest's deposit is refunded
