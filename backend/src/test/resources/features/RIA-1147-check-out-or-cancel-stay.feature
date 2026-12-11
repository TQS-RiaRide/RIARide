@RIA-1147
Feature: Check a guest out early or cancel a stay
  As a hotel manager, I want to check a guest out early or cancel a stay,
  so that the pass ends and the deposit can be refunded.

  Today is 30 November 2026 in Vila Ria. A guest with an active stay is checked in from 28
  November to 2 December.

  Background:
    Given a hub "Marés Centro" with an available bike "EB-1147" with 80 % battery
    And a hub "Marés Praia" with capacity 10 and 9 bikes docked

  @BR2 @BR9
  Scenario: Checking a guest out early ends the stay pass at the end of today
    Given a guest "Rita Almeida" with an active stay at "Marés Praia" is logged in
    And the guest has a "stay" pass that was never used
    And the hotel manager of "Marés Praia" is logged in
    When they check "Rita Almeida" out early
    Then the response status is 200
    And the response field "checkOut" is "2026-11-30"
    And the pass of "Rita Almeida" ends with the stay at "1 December 2026, 00:00" in Vila Ria

  @BR5 @BR9
  Scenario: The deposit is refunded once the pass of a guest checked out early has ended
    Given a guest "Rita Almeida" with an active stay at "Marés Praia" is logged in
    And the guest has a "stay" pass that was never used
    And the guest's pass was bought with a card saved for off-session charges
    And the payment sandbox accepts refunds
    And the hotel manager of "Marés Praia" checks "Rita Almeida" out early
    And it is "1 December 2026, 00:01" in Vila Ria
    When the job that closes ended passes runs
    And the deposits of the passes that ended are settled
    Then the payment sandbox refunds 50.00 EUR of the deposit
    And the guest's deposit is refunded

  @BR9
  Scenario: A trip that runs past the end of the check-out day is charged as overtime
    Given a guest "Rita Almeida" with an active stay at "Marés Praia" is logged in
    And the guest has a "stay" pass that was never used
    And the guest's pass was bought with a card saved for off-session charges
    And the payment sandbox accepts off-session charges
    And it is "30 November 2026, 23:30" in Vila Ria
    And the guest has a trip in progress with bike "EB-1147"
    And the hotel manager of "Marés Praia" checks "Rita Almeida" out early
    And it is "1 December 2026, 00:20" in Vila Ria
    When the guest ends the trip at hub "Marés Praia"
    Then the response status is 200
    And the guest is charged 2 blocks of 15 minutes of overtime, 4.00 EUR, off-session

  @BR1
  Scenario: A cancelled stay's code no longer works
    Given a stay at "Marés Praia" for guest "Tomás Ferreira" from "2026-12-05" to "2026-12-08"
    And the hotel manager of "Marés Praia" is logged in
    When they cancel the stay of "Tomás Ferreira"
    Then the response status is 200
    And the response field "status" is "CANCELLED"
    When a guest signs up with email "tomas.1147@example.test", password "Mares-Praia-2026" and that stay code
    Then the response is a problem detail with status 422
    And no account exists for "tomas.1147@example.test"

  # The product cannot refund the price of a pass, so a stay with one is not cancelled.
  @BR5
  Scenario: A stay whose guest already bought a pass cannot be cancelled
    Given a guest "Lena Fischer" with a stay at "Marés Praia" from "2026-12-05" to "2026-12-08" has bought a "stay" pass
    And the hotel manager of "Marés Praia" is logged in
    When they cancel the stay of "Lena Fischer"
    Then the response is a problem detail with status 409
    And the response field "title" is "Stay has a pass"
    And the stay of "Lena Fischer" is still "ACTIVE"

  @BR1
  Scenario Outline: A manager of another hotel is refused
    Given a stay at "Marés Praia" for guest "Rita Almeida" from "<check-in>" to "<check-out>"
    And the hotel manager of "Marés Centro" is logged in
    When they try to <action> the stay of "Rita Almeida"
    Then the response is a problem detail with status 403
    And the stay of "Rita Almeida" is still "ACTIVE"
    And the stay of "Rita Almeida" still checks out on "<check-out>"

    Examples:
      | action    | check-in   | check-out  |
      | check out | 2026-11-28 | 2026-12-02 |
      | cancel    | 2026-12-05 | 2026-12-08 |

  @BR1
  Scenario: A stay that has already started cannot be cancelled
    Given a stay at "Marés Praia" for guest "Rita Almeida" from "2026-11-30" to "2026-12-02"
    And the hotel manager of "Marés Praia" is logged in
    When they cancel the stay of "Rita Almeida"
    Then the response is a problem detail with status 409
    And the stay of "Rita Almeida" is still "ACTIVE"
