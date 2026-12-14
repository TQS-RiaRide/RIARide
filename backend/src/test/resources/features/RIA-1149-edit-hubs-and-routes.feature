@RIA-1149
Feature: Edit and remove hubs and suggested routes
  As an operator or hotel manager I want to correct or remove a hub or a route, so that mistakes do
  not stay forever.

  An operator or admin renames or moves a hub, and removes a hub with no bikes and no route. A
  removed hub leaves the network but stays in the database, so past trips and the service
  indicators keep it. A hotel manager edits and deletes the routes of their hotel; an admin, any
  route.

  Background:
    Given a hub "Marés Praia" with an available bike "EB-501" with 80 % battery
    And a tourist spot hub "Centro Histórico"
    And a tourist spot hub "Salinas de Vila Ria"

  Scenario: The operator renames and moves a hub
    Given an operator is logged in
    When the user changes hub "Centro Histórico" to "Praça da Ria" at 40.65, -8.66
    Then the response status is 200
    And the hub list shows "Praça da Ria" at 40.65, -8.66
    And the hub list does not show "Centro Histórico"

  Scenario: The operator removes a hub with no bikes and no route
    Given an operator is logged in
    When the user removes hub "Salinas de Vila Ria"
    Then the response status is 204
    And the hub list does not show "Salinas de Vila Ria"

  @BR10
  Scenario: A hub with bikes is not removed
    Given an operator is logged in
    When the user removes hub "Marés Praia"
    Then the response is a problem detail with status 409
    And the hub list still shows "Marés Praia"

  Scenario: A hub on a suggested route is not removed
    Given the hotel manager of "Marés Praia" has published the route "Ria em família" through "Marés Praia, Centro Histórico, Marés Praia"
    And an operator is logged in
    When the user removes hub "Centro Histórico"
    Then the response is a problem detail with status 409
    And the hub list still shows "Centro Histórico"

  Scenario: The hotel manager edits a route of their hotel
    Given the hotel manager of "Marés Praia" has published the route "Ria em família" through "Marés Praia, Centro Histórico, Marés Praia"
    When the hotel manager of "Marés Praia" changes the route "Ria em família" into "Volta das Salinas" through "Marés Praia, Salinas de Vila Ria, Marés Praia"
    Then the response status is 200
    And the route "Volta das Salinas" is published through "Marés Praia, Salinas de Vila Ria, Marés Praia"

  Scenario: The hotel manager deletes a route of their hotel
    Given the hotel manager of "Marés Praia" has published the route "Ria em família" through "Marés Praia, Centro Histórico, Marés Praia"
    When the hotel manager of "Marés Praia" deletes the route "Ria em família"
    Then the response status is 204
    And no route is listed

  Scenario: Another hotel's manager cannot edit the route
    Given the hotel manager of "Marés Praia" has published the route "Ria em família" through "Marés Praia, Centro Histórico, Marés Praia"
    When the hotel manager of "Marés Centro" changes the route "Ria em família" into "Volta" through "Marés Praia, Salinas de Vila Ria, Marés Praia"
    Then the response is a problem detail with status 403
    And the route "Ria em família" still goes through "Marés Praia, Centro Histórico, Marés Praia"

  Scenario: Another hotel's manager cannot delete the route
    Given the hotel manager of "Marés Praia" has published the route "Ria em família" through "Marés Praia, Centro Histórico, Marés Praia"
    When the hotel manager of "Marés Centro" deletes the route "Ria em família"
    Then the response is a problem detail with status 403
    And the route "Ria em família" still goes through "Marés Praia, Centro Histórico, Marés Praia"
