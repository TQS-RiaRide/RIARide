@RIA-121
Feature: Set the base pass prices
  As a hotel manager, I want to set the base price of each pass type,
  so that it is the same at the three hotels.

  One price per pass type for the whole hotel group (BR3). The 1-day pass costs 10.00 EUR until
  a manager changes it (the seeded value); the deposit is not changed here.

  @BR3
  Scenario Outline: A new price for the 1-day pass applies to new purchases at every hotel
    Given the hotel manager of "Marés Centro" has set the price of the "1-day" pass to 12.00 EUR
    And a guest "Rita Almeida" with an active stay at "<hotel>" is logged in
    And the payment sandbox accepts the card
    When the guest buys a "1-day" pass
    Then the response status is 201
    And the payment sandbox charged 12.00 EUR for the pass

    Examples:
      | hotel         |
      | Marés Centro  |
      | Marés Praia   |
      | Marés Salinas |

  @BR3
  Scenario: A pass already bought keeps its original price
    Given a guest "Rita Almeida" with an active stay at "Marés Praia" is logged in
    And the payment sandbox accepts the card
    And the guest buys a "1-day" pass
    When the hotel manager of "Marés Centro" sets the price of the "1-day" pass to 12.00 EUR
    Then the response status is 200
    And the guest's pass keeps its price of 10.00 EUR
