@RIA-118
Feature: View trips and charges
  As a hotel guest, I want to see my trips and what I paid,
  so that I have no surprises.

  The guest's history reads the trips from the API, newest first. A trip that lasted longer than the
  maximum duration of 3 hours shows its overtime, charged per block of 15 minutes (BR7).

  Background:
    Given a hub "Marés Centro" with these bikes:
      | code   | status    | battery |
      | EB-511 | available | 80      |
      | EB-512 | available | 80      |
    And a hub "Marés Praia" with capacity 10 and 8 bikes docked
    And a guest "Rita Almeida" with an active stay at "Marés Centro" is logged in
    And the guest has a valid "stay" pass
    And the guest's pass was bought with a card saved for off-session charges
    And the payment sandbox accepts off-session charges

  @BR7
  Scenario: A guest with two trips, one of them with overtime, sees both trips and the overtime amount
    Given the guest has a trip in progress with bike "EB-511"
    And the trip has lasted 1 h 0 min
    And the guest has ended the trip at hub "Marés Praia"
    And the guest has a trip in progress with bike "EB-512"
    And the trip has lasted 3 h 20 min
    And the guest has ended the trip at hub "Marés Praia"
    When the guest opens their trip history
    Then the response status is 200
    And the history lists the trips with bikes "EB-512, EB-511" in that order
    And the trip with bike "EB-512" shows 2 blocks of 15 minutes of overtime, 4.00 EUR
    And the trip with bike "EB-511" shows no overtime

  Scenario: A trip still in progress is listed, with no overtime yet
    Given the guest has a trip in progress with bike "EB-511"
    When the guest opens their trip history
    Then the response status is 200
    And the history lists the trips with bikes "EB-511" in that order
    And the trip with bike "EB-511" has no overtime yet

  Scenario: A guest who has not made a trip sees an empty history
    When the guest opens their trip history
    Then the response status is 200
    And the history is empty
