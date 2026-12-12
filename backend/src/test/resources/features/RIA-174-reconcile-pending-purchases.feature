@RIA-174
Feature: Settle pass purchases left pending
  As a guest, I want a pass purchase that was interrupted to end either with my pass or with no
  charge, so that I am never charged without a pass nor stopped from buying one.

  A purchase reserves the pass as pending before the card is charged. If the backend stops before
  it records the outcome, the reservation stays pending. A purchase pending for more than
  15 minutes is checked against the payment sandbox, by the reference it was sent with.

  Background:
    Given a guest "Rita Almeida" with an active stay at "Marés Salinas" is logged in

  Scenario: A purchase whose payment went through gives the guest the pass
    Given the guest's "stay" pass purchase was left pending 20 minutes ago
    And the payment sandbox shows a successful payment for that purchase
    When the pending purchases are settled
    Then the guest has a "stay" pass that is not active yet
    And the payment of that purchase is recorded

  Scenario: A purchase with no successful payment is released
    Given the guest's "stay" pass purchase was left pending 20 minutes ago
    And the payment sandbox shows no payment for that purchase
    When the pending purchases are settled
    Then the guest has no pass

  Scenario: A purchase whose payment is still processing stays pending
    Given the guest's "stay" pass purchase was left pending 20 minutes ago
    And the payment sandbox shows a payment still processing for that purchase
    When the pending purchases are settled
    Then the guest's pass purchase is still pending

  Scenario: A purchase pending for less than 15 minutes is left alone
    Given the guest's "stay" pass purchase was left pending 5 minutes ago
    When the pending purchases are settled
    Then the guest's pass purchase is still pending
    And the payment sandbox was not asked about it
