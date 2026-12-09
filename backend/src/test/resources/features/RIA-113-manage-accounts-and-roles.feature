@RIA-113
Feature: Manage accounts and roles
  As an admin, I want to manage user accounts and roles,
  so that I control who accesses what.

  Accounts live in Keycloak (ADR 0009); the admin changes them through the backend, which uses
  the Keycloak Admin API. Only the staff roles OPERATOR, TECHNICIAN and ADMIN are given or taken
  away here: GUEST comes with a stay and HOTEL_MANAGER with a hotel. A role change counts at the
  user's next login, when Keycloak issues a token with the new roles. An admin can never remove
  their own admin role or deactivate their own account.

  Background:
    Given an admin "Clara Sousa" is logged in
    And a RodaLeve account "Bruno Costa" with only the "OPERATOR" role

  Scenario: A user given the technician role can see the ticket list
    Given "Bruno Costa" cannot see the technician ticket list
    When the admin gives "Bruno Costa" the roles "OPERATOR, TECHNICIAN"
    Then the response status is 200
    When "Bruno Costa" logs in again
    Then "Bruno Costa" can see the technician ticket list

  Scenario: A deactivated account cannot log in
    Given "Bruno Costa" can log in
    When the admin deactivates the account of "Bruno Costa"
    Then the response status is 200
    And the login of "Bruno Costa" is refused

  Scenario: An admin cannot remove their own admin role
    When the admin gives themself the roles "OPERATOR"
    Then the response is a problem detail with status 409

  Scenario: An operator cannot manage accounts
    Given a user "Rui Almeida" with the "OPERATOR" role is logged in
    When the user sends PUT "/api/v1/admin/accounts/{id}/status" for "Bruno Costa" with body '{"active": false}'
    Then the response is a problem detail with status 403
    And "Bruno Costa" can log in
