@RIA-3823
Feature: Per-hotel allowed vehicle types
  As a hotel manager, I want to choose which vehicle types my hotel's guests may book and ride,
  so that I control the mobility rules for my hotel.

  Background:
    Given a hub "Marés Centro" with an available bike "EB-401" with 80 % battery
    And hub "Marés Centro" also has an available e-scooter "ES-401" with 80 % battery
    And a guest "Rita Almeida" with an active stay at "Marés Centro" is logged in
    And the guest has a valid "stay" pass

  @BR14
  Scenario: A guest cannot book or start a disallowed vehicle type for their hotel
    Given the hotel manager of "Marés Centro" allows only vehicle types "E_BIKE"
    When the guest books bike "ES-401"
    Then the response is a problem detail with status 409
    And the problem detail title is "Vehicle type not allowed"
    When the guest starts a trip with bike "ES-401"
    Then the response is a problem detail with status 409
    And the problem detail title is "Vehicle type not allowed"
    When the guest books bike "EB-401"
    Then the response status is 201

  @BR14
  Scenario: A guest at another hotel can still book an e-scooter
    Given the hotel manager of "Marés Centro" allows only vehicle types "E_BIKE"
    And a guest "João Costa" with an active stay at "Marés Praia" is logged in
    And the guest has a valid "stay" pass
    When the guest books bike "ES-401"
    Then the response status is 201

  @BR14
  Scenario: Starting a held vehicle fails and releases it when the hotel disallows its type
    Given the guest has booked bike "ES-401"
    And the hotel manager of "Marés Centro" allows only vehicle types "E_BIKE"
    When the guest starts a trip with bike "ES-401"
    Then the response is a problem detail with status 409
    And the problem detail title is "Vehicle type not allowed"
    And bike "ES-401" is "available"

  @BR14
  Scenario: A hotel manager cannot save an empty list of allowed vehicle types
    When the hotel manager of "Marés Centro" tries to allow vehicle types ""
    Then the response is a problem detail with status 400

  @BR14
  Scenario: A hotel manager cannot change another hotel's allowed vehicle types
    When the hotel manager of "Marés Centro" tries to change "Marés Praia" allowed vehicle types to "E_BIKE"
    Then the response is a problem detail with status 403

  @BR14
  Scenario: Guests can filter hub vehicles by type
    When the guest lists the vehicles of type "E_SCOOTER" at hub "Marés Centro"
    Then the response status is 200
    And the listed vehicle codes are "ES-401"
    When the guest lists the vehicles of type "E_BIKE" at hub "Marés Centro"
    Then the response status is 200
    And the listed vehicle codes are "EB-401"
