@RIA-115
Feature: Create a suggested route
  As a hotel manager, I want to create routes with an ordered list of hubs,
  so that I can suggest rides to guests.

  A route starts at a hotel's hub and comes back to the same hotel (Product Owner, 2 December).
  A hotel manager publishes routes from their own hotel; an admin from any hotel.

  Background:
    Given a hub "Marés Praia" with an available bike "EB-501" with 80 % battery
    And a tourist spot hub "Centro Histórico"
    And a tourist spot hub "Salinas de Vila Ria"

  Scenario: A route that starts and ends at the hotel is published
    When the hotel manager of "Marés Praia" publishes the route "Ria em família" through "Marés Praia, Centro Histórico, Salinas de Vila Ria, Marés Praia"
    Then the response status is 201
    And the route "Ria em família" is published through "Marés Praia, Centro Histórico, Salinas de Vila Ria, Marés Praia"

  Scenario Outline: A route that does not start and end at a hotel is refused
    When the hotel manager of "Marés Praia" publishes the route "Ria em família" through "<hubs>"
    Then the response is a problem detail with status 400
    And the problem detail reports an invalid field "hubIds"
    And no route is published

    Examples:
      | hubs                                                    |
      | Marés Praia, Centro Histórico, Salinas de Vila Ria      |
      | Centro Histórico, Marés Praia, Salinas de Vila Ria      |
      | Centro Histórico, Marés Praia, Centro Histórico         |
