@RIA-117
Feature: See my pass
  As a hotel guest, I want to see the type and validity of my pass,
  so that I know until when I can use the bikes.

  The guest's dashboard reads the open pass from GET /api/v1/passes/current and shows until when
  it is valid (PassCard). The guest checks out on 2 December 2026, so the stay, and with it a stay
  pass, ends at 00:00 on 3 December in Vila Ria (BR9, Product Owner decision in RIA-87).

  Background:
    Given a hub "Marés Centro" with an available bike "EB-601" with 80 % battery
    And a guest "Rita Almeida" with an active stay at "Marés Centro" is logged in

  @BR2 @BR9
  Scenario: An active stay pass is valid until the end of the stay
    Given the guest has a "stay" pass that was never used
    And the guest has a "starting" trip with bike "EB-601"
    And telemetry reports that bike "EB-601" is unlocked
    # The unlock arrives over MQTT, so the scenario waits for the trip to start (and the pass with it).
    And the trip is "in progress"
    When the guest opens their pass
    Then the response status is 200
    And the guest's "stay" pass is active until "3 December 2026, 00:00" in Vila Ria

  # BR4: an unused 1-day pass has not started its 24 hours yet, but cannot outlast the stay.
  @BR4
  Scenario: An unused 1-day pass is valid at the latest until the end of the stay
    Given the guest has a "1-day" pass that was never used
    When the guest opens their pass
    Then the response status is 200
    And the guest's "1-day" pass is not active, and the stay ends at "3 December 2026, 00:00" in Vila Ria

  # BR2: the cap only matters when the pass's own time runs out first.
  @BR2
  Scenario: An active 1-day pass is valid until its own expiry, before the stay ends
    Given the guest has an active "1-day" pass that expires at "1 December 2026, 15:00"
    When the guest opens their pass
    Then the response status is 200
    And the guest's "1-day" pass is active until "1 December 2026, 15:00" in Vila Ria

  Scenario: A guest without a pass has no current pass
    When the guest opens their pass
    Then the response is a problem detail with status 404
