@RIA-120 @wip
Feature: Fleet dashboard
  As an operator, I want to see the fleet status and the open tickets,
  so that I know where bikes are missing and what needs repair.

  The scenarios have no step definitions yet (@wip, excluded from CI); RIA-120 adds them. A hub's
  occupancy is its docked bikes against its capacity (BR10). A bike with an open ticket stays
  docked, in maintenance, so it still takes its slot. The dashboard lists only the open tickets;
  a closed ticket (RIA-94) leaves it.

  Background:
    Given a hub "Marés Centro" with capacity 10 and 10 bikes docked
    And a hub "Marés Praia" with capacity 10 and 0 bikes docked
    And a hub "Marés Praia" with these bikes:
      | code   | status    | battery |
      | EB-601 | available | 80      |
      | EB-602 | available | 80      |
    And an operator is logged in

  @BR10
  Scenario: The operator sees the occupancy of each hub and the two open tickets
    Given an open ticket for bike "EB-601" that is assigned to nobody
    And an open ticket for bike "EB-602" assigned to technician "Tiago Ramos"
    When the operator opens the fleet dashboard
    Then the response status is 200
    And the dashboard shows hub "Marés Centro" with 10 of 10 slots taken
    And the dashboard shows hub "Marés Praia" with 2 of 10 slots taken
    And the dashboard lists exactly the open tickets for bikes "EB-601, EB-602"

  Scenario: A closed ticket is not on the dashboard
    Given the operator has opened a ticket for bike "EB-601" with the fault "Flat rear tyre"
    And the ticket for bike "EB-601" is assigned to technician "Tiago Ramos"
    And technician "Tiago Ramos" has closed the ticket for bike "EB-601"
    When the operator opens the fleet dashboard
    Then the response status is 200
    And the dashboard lists no open ticket

  Scenario: A guest cannot open the fleet dashboard
    Given a user "Rita Almeida" with the "guest" role is logged in
    When the user opens the fleet dashboard
    Then the response is a problem detail with status 403
