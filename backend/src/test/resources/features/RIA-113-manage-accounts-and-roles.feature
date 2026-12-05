@RIA-113 @wip
Feature: Manage accounts and roles
  As an admin, I want to manage user accounts and roles,
  so that I control who accesses what.

  The scenarios have no step definitions yet (@wip, excluded from CI); RIA-113 adds them. Accounts
  and roles live in Keycloak; the backend changes them through the Keycloak Admin API. A new role
  applies from the user's next login, when Keycloak issues a token that carries it.

  Background:
    Given an admin is logged in

  Scenario: A user given the technician role can see the ticket list
    Given a user "Tiago Ramos" with the operator role and no technician role
    When the admin gives "Tiago Ramos" the technician role
    Then the response status is 204
    And after logging in again, "Tiago Ramos" can list the tickets assigned to them

  Scenario: A deactivated account cannot log in
    Given a user "Tiago Ramos" with the technician role
    When the admin deactivates the account of "Tiago Ramos"
    Then the response status is 204
    And the login of "Tiago Ramos" is refused

  Scenario: An admin cannot remove their own admin role
    When the admin removes the admin role from their own account
    Then the response is a problem detail with status 409
    And the admin still has the admin role

  Scenario: An operator cannot change roles
    Given a user "Tiago Ramos" with the operator role and no technician role
    And an operator is logged in
    When the operator gives "Tiago Ramos" the technician role
    Then the response is a problem detail with status 403
    And "Tiago Ramos" does not have the technician role
