@RIA-117
Feature: View my pass
  As a hotel guest, I want to see the type and validity of my pass,
  so that I know until when I can use the bikes.

  The guest's dashboard reads the pass from the API. A pass ends at its expiry once a first trip has
  activated it (BR4), and never after the end of the stay (BR2): midnight after the check-out day in
  Vila Ria (Product Owner decision, RIA-87). The guest checks out on 2 December 2026, so the stay
  ends at 00:00 on 3 December.

  Background:
    Given a hub "Marés Centro" with an available bike "EB-501" with 80 % battery
    And a guest "Rita Almeida" with an active stay at "Marés Centro" is logged in

  @BR2 @BR9
  Scenario: An active stay pass ends at the check-out date and time
    Given the guest has a "stay" pass that was never used
    And the guest has a trip in progress with bike "EB-501"
    When the guest opens their pass
    Then the response status is 200
    And the pass shown is an active "stay" pass
    And the pass shown ends at "3 December 2026, 00:00" in Vila Ria

  @BR2
  Scenario: An active 1-day pass ends at its expiry, before the end of the stay
    Given the guest has an active "1-day" pass that expires at "1 December 2026, 09:30"
    When the guest opens their pass
    Then the response status is 200
    And the pass shown is an active "1-day" pass
    And the pass shown ends at "1 December 2026, 09:30" in Vila Ria

  @BR4
  Scenario: A pass not used yet has no end time, and can be used until the stay ends
    Given the guest has a "3-day" pass that was never used
    When the guest opens their pass
    Then the response status is 200
    And the pass shown is a "3-day" pass that is not active yet
    And the pass shown has no end time
    And the pass shown can be used until "3 December 2026, 00:00" in Vila Ria

  Scenario: A guest without a pass is told they have none
    When the guest opens their pass
    Then the response is a problem detail with status 404
