@smoke
Feature: Acceptance test setup
  Checks that Cucumber reaches the running application through REST Assured.
  It is the smoke check of the acceptance setup; the story features hold the business scenarios.

  Scenario: The application reports that it is healthy
    When a client sends GET "/actuator/health"
    Then the response status is 200
    And the response field "status" is "UP"
