@RIA-123 @wip
Feature: Technical metrics
  As a hotel manager, I want to see API latency, error rate and telemetry lag,
  so that I know whether the platform is working well.

  The scenarios have no step definitions yet (@wip, excluded from CI); RIA-123 adds them. The values
  come from Micrometer. The telemetry lag is the time a reading is received minus the time the
  simulator emitted it (SLO3). API latency and error rate change from run to run, so the scenarios
  check that they are shown and that a server error counts; only the lag is checked exactly
  (Product Owner decision, RIA-127).

  Background:
    Given a hub "Marés Centro" with an available bike "EB-801" with 80 % battery
    And the hotel manager of "Marés Centro" is logged in

  Scenario: The manager sees the API latency, the error rate and the telemetry lag
    Given telemetry reports that bike "EB-801" has 75 % battery, emitted 2 seconds before it is received
    When the manager opens the technical metrics
    Then the response status is 200
    And the technical metrics show the API latency and the error rate
    And the technical metrics show a telemetry lag of 2 seconds

  Scenario: A server error counts towards the error rate
    Given the API has answered a request with a server error
    When the manager opens the technical metrics
    Then the response status is 200
    And the technical metrics show an error rate above zero

  Scenario: A guest cannot open the technical metrics
    Given a user "Rita Almeida" with the "guest" role is logged in
    When the user opens the technical metrics
    Then the response is a problem detail with status 403
