@RIA-116
Feature: View a suggested route
  As a hotel guest, I want to see the suggested routes and the available bikes at the first hub,
  so that I can plan my ride.

  The bikes counted are the ones the guest can book: available, with at least 20 % battery (BR12).

  Background:
    Given a hub "Marés Praia" with these bikes:
      | code   | status      | battery |
      | EB-511 | available   | 80      |
      | EB-512 | available   | 15      |
      | EB-513 | maintenance | 90      |
      | EB-514 | available   | 60      |
    And a tourist spot hub "Centro Histórico"
    And the hotel manager of "Marés Praia" has published the route "Ria em família" through "Marés Praia, Centro Histórico, Marés Praia"
    And a guest "Rita Almeida" with an active stay at "Marés Praia" is logged in

  @BR12
  Scenario: The guest opens a route and sees its hubs in order and the bikes to book at the first hub
    When the guest opens the route "Ria em família"
    Then the response status is 200
    And the route goes through "Marés Praia, Centro Histórico, Marés Praia"
    And the route has 2 bikes to book at its first hub
