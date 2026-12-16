@RIA-1142
Feature: A returning guest adds a new stay to their account
  As a returning guest, I want to enter the stay code of my new stay,
  so that I can ride again with the account I already have.

  The acceptance tests run with today fixed at 30 November 2026 in Vila Ria. The guest's earlier
  stay ended on 14 November.

  Background:
    Given a guest "Rita Almeida" whose stay at "Marés Centro" from "2026-11-10" to "2026-11-14" has ended is logged in

  @BR1
  Scenario: A returning guest adds a new stay and can buy a pass
    Given a stay at "Marés Praia" for guest "Rita Almeida" from "2026-11-29" to "2026-12-03"
    And the payment sandbox accepts the card
    When the guest adds that stay to their account
    Then the response status is 201
    And the guest's account is linked to that stay
    When the guest buys a "stay" pass
    Then the response status is 201

  @BR1
  Scenario: Past trips and charges stay visible after the new stay is added
    Given the guest rode bike "EB-301" for 3 h 20 min during their earlier stay
    And a stay at "Marés Praia" for guest "Rita Almeida" from "2026-11-29" to "2026-12-03"
    When the guest adds that stay to their account
    And the guest lists their trips
    Then the response status is 200
    And the guest still sees the trip with bike "EB-301" and its overtime of 4.00 EUR

  @BR1
  Scenario: An unknown stay code is refused
    When the guest adds the stay code "ZZZZ2222" to their account
    Then the response is a problem detail with status 422
    And the problem detail title is "Invalid stay code"
    And the guest's account is still linked to the earlier stay

  @BR1
  Scenario: A stay code that another account uses is refused
    Given a stay at "Marés Praia" for guest "Tomás Ferreira" from "2026-11-29" to "2026-12-03"
    And another guest signed up with that stay code
    When the guest adds that stay to their account
    Then the response is a problem detail with status 422
    And the problem detail title is "Invalid stay code"
    And the guest's account is still linked to the earlier stay

  @BR1
  Scenario Outline: A stay that is not active is refused
    Given a stay at "Marés Praia" for guest "Rita Almeida" from "<check-in>" to "<check-out>"
    When the guest adds that stay to their account
    Then the response is a problem detail with status 422
    And the problem detail title is "<title>"
    And the guest's account is still linked to the earlier stay

    Examples:
      | check-in   | check-out  | title              |
      | 2026-11-20 | 2026-11-29 | Stay already ended |
      | 2026-12-01 | 2026-12-04 | Stay not started   |

  # One stay at a time: a stay that has not ended is never replaced, not even on its check-out day.
  @BR1
  Scenario: A guest whose stay has not ended cannot replace it
    Given the guest's stay only ends on "2026-11-30"
    And a stay at "Marés Praia" for guest "Rita Almeida" from "2026-11-30" to "2026-12-03"
    When the guest adds that stay to their account
    Then the response is a problem detail with status 409
    And the problem detail title is "Current stay not ended"
    And the guest's account is still linked to the earlier stay
