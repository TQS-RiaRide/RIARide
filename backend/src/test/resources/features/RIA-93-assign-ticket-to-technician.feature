@RIA-93
Feature: Assign a ticket to a technician
  As an operator, I want to assign tickets to technicians,
  so that the work is shared.

  # Generated from the OpenSpec change ria-93-assign-ticket-to-technician
  # (specs/maintenance-ticket-assignment/spec.md). Technicians are Keycloak users with the
  # TECHNICIAN realm role; the platform checks the role when a ticket is assigned.

  Background:
    Given a hub "Marés Centro" with an available bike "EB-501" with 80 % battery

  @TEST_RIA-184
  Scenario: Assigned ticket appears in the technician's list
    Given an open ticket for bike "EB-501" that is assigned to nobody
    And a user "Bruno Costa" with the technician role
    When an operator assigns the ticket to "Bruno Costa"
    And "Bruno Costa" lists the tickets assigned to them
    Then the list contains the ticket for bike "EB-501"

  Scenario: Operator assigns an open ticket
    Given an open ticket for bike "EB-501" that is assigned to nobody
    And a user "Bruno Costa" with the technician role
    When an operator assigns the ticket to "Bruno Costa"
    Then the response status is 200
    And the ticket is assigned to "Bruno Costa", at the time of the request
    And the ticket is still "OPEN"

  Scenario: Admin assigns an open ticket
    Given an open ticket for bike "EB-501" that is assigned to nobody
    And a user "Bruno Costa" with the technician role
    When an admin assigns the ticket to "Bruno Costa"
    Then the response status is 200
    And the ticket is assigned to "Bruno Costa"

  Scenario: Operator reassigns a ticket to another technician
    Given an open ticket for bike "EB-501" assigned to technician "Bruno Costa"
    And a user "Carla Dias" with the technician role
    When an operator assigns the ticket to "Carla Dias"
    Then the response status is 200
    And the ticket is assigned to "Carla Dias" and no longer to "Bruno Costa"

  # The time of the first assignment is kept, so the time to repair is not reset.
  Scenario: Assigning a ticket to the technician it already has
    Given an open ticket for bike "EB-501" assigned to technician "Bruno Costa"
    When an operator assigns the ticket to "Bruno Costa" again
    Then the response status is 200
    And the ticket is assigned to "Bruno Costa", still with the time of the first assignment

  Scenario: Assigning to a user who is not a technician
    Given an open ticket for bike "EB-501" that is assigned to nobody
    And a user with the operator role and no technician role
    When an operator assigns the ticket to that user
    Then the response is a problem detail with status 422
    And the problem detail reports an invalid field "technicianId"
    And the ticket is still assigned to nobody

  # A disabled user could never sign in to see the ticket (Product Owner, 29 November 2026).
  Scenario: Assigning to a technician whose account is disabled
    Given an open ticket for bike "EB-501" that is assigned to nobody
    And a user with the technician role whose account is disabled
    When an operator assigns the ticket to that user
    Then the response is a problem detail with status 422
    And the problem detail reports an invalid field "technicianId"
    And the ticket is still assigned to nobody

  Scenario: Assigning to a user who does not exist
    Given an open ticket for bike "EB-501" that is assigned to nobody
    When an operator assigns the ticket to a user id that names no user
    Then the response is a problem detail with status 422
    And the problem detail reports an invalid field "technicianId"
    And the ticket is still assigned to nobody

  # RIA-94 adds the closed status, and with it the step "Given a ticket that is no longer open"
  # and this scenario's step definitions; until then the runner excludes it (@wip).
  @wip
  Scenario: Assigning a ticket that is no longer open
    Given a ticket that is no longer open
    When an operator assigns it to a technician
    Then the response is a problem detail with status 409
    And the ticket's technician does not change

  Scenario: Ticket does not exist
    When an operator assigns a ticket id that names no ticket to a technician
    Then the response is a problem detail with status 404

  Scenario Outline: Technician id is missing or malformed
    Given an open ticket for bike "EB-501" that is assigned to nobody
    When an operator sends an assignment <assignment>
    Then the response is a problem detail with status 400
    And the problem detail reports an invalid field "technicianId"
    And the ticket does not change

    Examples:
      | assignment                           |
      | with no technician id                |
      | with the technician id ""            |
      | with the technician id "bruno.costa" |

  # A Keycloak user id is a canonical lowercase UUID, 36 characters long.
  Scenario Outline: Technician id at the limits of the user id format
    Given an open ticket for bike "EB-501" that is assigned to nobody
    And a user "Bruno Costa" with the technician role
    When an operator assigns the ticket to the user id of "Bruno Costa" <changed>
    Then the response is a problem detail with status 400
    And the problem detail reports an invalid field "technicianId"
    And the identity provider is not called

    Examples:
      | changed                    |
      | in uppercase               |
      | without its last character |
      | with one more character    |

  Scenario: Body that is not JSON
    Given an open ticket for bike "EB-501" that is assigned to nobody
    When an operator sends an assignment whose body is not JSON
    Then the response is a problem detail with status 400
    And the ticket does not change

  Scenario: An unknown ticket is reported before the technician is checked
    Given a user with the operator role and no technician role
    When an operator assigns a ticket id that names no ticket to that user
    Then the response is a problem detail with status 404
    And the identity provider is not called

  Scenario: A technician tries to assign a ticket
    Given an open ticket for bike "EB-501" that is assigned to nobody
    When a user with only the technician role assigns it
    Then the response status is 403
    And the ticket does not change

  Scenario: An unauthenticated caller tries to assign a ticket
    When a caller without a token assigns a ticket
    Then the response status is 401

  Scenario: Identity provider unavailable
    Given an open ticket for bike "EB-501" that is assigned to nobody
    And a user "Bruno Costa" with the technician role
    And the identity provider cannot be reached
    When an operator assigns the ticket to "Bruno Costa"
    Then the response is a problem detail with status 503
    And the ticket is still assigned to nobody

  Scenario: Tickets are listed by deadline, and only the technician's own
    Given technician "Bruno Costa" has two open tickets, due at "12:00" and at "10:00"
    And technician "Carla Dias" has one open ticket
    And one open ticket is assigned to nobody
    When "Bruno Costa" lists the tickets assigned to them
    Then the list contains exactly the two tickets of "Bruno Costa", the one due at "10:00" first

  Scenario: Technician with no tickets
    Given a technician with no ticket assigned
    When they list the tickets assigned to them
    Then the response status is 200
    And the list is empty

  Scenario: A reassigned ticket leaves the previous technician's list
    Given an open ticket for bike "EB-501" assigned to technician "Bruno Costa"
    And a user "Carla Dias" with the technician role
    When an operator reassigns it to "Carla Dias"
    Then the ticket is not in the list of "Bruno Costa"
    And the ticket is in the list of "Carla Dias"

  Scenario: An operator asks for the technician's list
    When a user with only the operator role lists the tickets assigned to them
    Then the response status is 403
