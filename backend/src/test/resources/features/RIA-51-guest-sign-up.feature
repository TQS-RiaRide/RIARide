@RIA-51
Feature: Guest sign-up with a stay code
  As a guest, I want to create an account with my email, a password and my stay code,
  so that I can buy a pass and use the bikes.

  The acceptance tests run with today fixed at 30 November 2026 in Vila Ria.

  @TEST_RIA-148 @BR1
  Scenario: A guest with a stay code for an active stay signs up
    Given a stay at "Marés Centro" for guest "Rita Almeida" from "2026-11-28" to "2026-12-02"
    And today is "2026-11-30"
    When a guest signs up with email "rita.almeida@example.test", password "Sunny-Ria-2026" and that stay code
    Then the response status is 201
    And an account exists for "rita.almeida@example.test" linked to that stay

  # BR1: the stay is still active on its check-out day.
  @BR1
  Scenario: A guest can still sign up on the check-out day
    Given a stay at "Marés Centro" for guest "Rita Almeida" from "2026-11-27" to "2026-11-30"
    And today is "2026-11-30"
    When a guest signs up with email "rita.almeida@example.test", password "Sunny-Ria-2026" and that stay code
    Then the response status is 201
    And an account exists for "rita.almeida@example.test" linked to that stay

  @BR1
  Scenario: A guest with a stay code for an ended stay cannot sign up
    Given a stay at "Marés Centro" for guest "Rita Almeida" from "2026-11-25" to "2026-11-29"
    And today is "2026-11-30"
    When a guest signs up with email "rita.almeida@example.test", password "Sunny-Ria-2026" and that stay code
    Then the response is a problem detail with status 422
    And the problem detail says the stay has already ended
    And no account exists for "rita.almeida@example.test"

  # RIA-1141. BR1: a stay is not active before its check-in day in Vila Ria.
  @RIA-51 @BR1
  Scenario: A guest cannot sign up before the check-in day
    Given a stay at "Marés Centro" for guest "Rita Almeida" from "2026-12-30" to "2027-01-03"
    And today is "2026-11-30"
    When a guest signs up with email "rita.almeida@example.test", password "Sunny-Ria-2026" and that stay code
    Then the response is a problem detail with status 422
    And the problem detail says the stay starts on "2026-12-30"
    And no account exists for "rita.almeida@example.test"

  # RIA-1141. BR1: the check-in day itself is active.
  @RIA-51 @BR1
  Scenario: A guest can sign up on the check-in day
    Given a stay at "Marés Centro" for guest "Rita Almeida" from "2026-11-30" to "2026-12-02"
    And today is "2026-11-30"
    When a guest signs up with email "rita.almeida@example.test", password "Sunny-Ria-2026" and that stay code
    Then the response status is 201
    And an account exists for "rita.almeida@example.test" linked to that stay
