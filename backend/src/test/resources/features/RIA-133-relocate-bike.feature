@RIA-133
Feature: Move a bike to another hub
  As an operator, I want to move a docked bike to another hub,
  so that I can redistribute the fleet where guests need it.

  Background:
    Given an operator is logged in
    And a hub "Marés Centro" with these bikes:
      | code   | status      | battery |
      | EB-701 | available   | 80      |
      | EB-702 | reserved    | 80      |
      | EB-703 | maintenance | 80      |
    And these hubs:
      | name         | latitude | longitude | capacity | docked |
      | Marés Praia  | 40.6405  | -8.7538   | 2        | 1      |
      | Marés Salinas | 40.6601 | -8.6120   | 1        | 1      |

  @BR10
  Scenario: The operator moves an available bike to a hub with a free slot
    When the operator moves bike "EB-701" to hub "Marés Praia"
    Then the response status is 200
    And bike "EB-701" is docked at hub "Marés Praia"

  Scenario: A bike in maintenance keeps its status when it moves
    When the operator moves bike "EB-703" to hub "Marés Praia"
    Then the response status is 200
    And bike "EB-703" is "maintenance"

  @BR10
  Scenario: A full hub does not take another bike
    When the operator moves bike "EB-701" to hub "Marés Salinas"
    Then the response is a problem detail with status 409
    And bike "EB-701" is docked at hub "Marés Centro"

  @BR11
  Scenario: A reserved bike cannot be moved
    When the operator moves bike "EB-702" to hub "Marés Praia"
    Then the response is a problem detail with status 409
    And bike "EB-702" is docked at hub "Marés Centro"
