@RIA-3830
Feature: A guest reports a problem with the bike they ride
  As a guest, I want to tell the operator that the bike I ride has a problem,
  so that it is repaired and the next guest does not get a bike that fails.

  The report is for the bike of one of the guest's own trips, in progress or just ended, never for
  a bike the guest names. It opens an ordinary maintenance ticket, due 24 hours later (RIA-92),
  and a trip reports one problem at most. A bike in use is flagged and goes to maintenance when
  its trip ends, so the rider is not left on the road.

  Background:
    Given a hub "Marés Centro" with an available bike "EB-931" with 80 % battery
    And a hub "Marés Praia" with capacity 10 and 2 bikes docked
    And a guest "Rita Almeida" with an active stay at "Marés Centro" is logged in
    And the guest has a valid "stay" pass

  Scenario: A guest reports a problem during the trip and the bike goes to maintenance when it ends
    Given the guest has a trip in progress with bike "EB-931"
    When the guest reports the problem "The brake squeals" with the trip
    Then the response status is 201
    And a ticket for bike "EB-931" is opened by the guest, due 24 hours after it was opened
    And the trip is "in progress"
    And bike "EB-931" is "in use"
    When the guest ends the trip at hub "Marés Praia"
    Then bike "EB-931" is "maintenance"

  Scenario: A second report for the same trip opens no second ticket
    Given the guest has a trip in progress with bike "EB-931"
    And the guest reports the problem "The brake squeals" with the trip
    When the guest reports the problem "It still squeals" with the trip
    Then the response is a problem detail with status 409

  Scenario: A report with no description is refused and no ticket is opened
    Given the guest has a trip in progress with bike "EB-931"
    When the guest reports the problem " " with the trip
    Then the response status is 400
    And bike "EB-931" has no ticket
