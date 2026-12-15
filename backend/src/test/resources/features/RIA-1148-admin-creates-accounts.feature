@RIA-1148
Feature: The admin creates staff and hotel manager accounts
  As an admin, I want to create accounts for operators, technicians and hotel managers,
  so that nobody needs the Keycloak console.

  Accounts live in Keycloak (ADR 0009). The backend creates them with the Keycloak Admin API and
  answers once with a temporary password, which the new user must change at the first login (the
  project has no SMTP to send an invitation). A hotel manager account carries its hotel in the
  hotel_id token claim. Admin accounts are not created here.

  Background:
    Given an admin "Clara Sousa" is logged in

  Scenario: A new technician chooses a password and sees the technician ticket list
    When the admin creates a "TECHNICIAN" account for "Nuno Faria"
    Then the response status is 201
    And the response holds a temporary password for the new account
    And the temporary password of "Nuno Faria" must be changed before logging in
    When "Nuno Faria" chooses their own password
    Then "Nuno Faria" can see the technician ticket list

  Scenario: A new hotel manager's token carries their hotel
    When the admin creates a hotel manager account for "Lia Moura" of "Marés Praia"
    Then the response status is 201
    When "Lia Moura" chooses their own password
    Then the token of "Lia Moura" carries the "HOTEL_MANAGER" role and the hotel "Marés Praia"

  Scenario: A new operator gets only the operator role
    When the admin creates a "OPERATOR" account for "Rita Nobre"
    Then the response status is 201
    When "Rita Nobre" chooses their own password
    Then the token of "Rita Nobre" carries only the "OPERATOR" platform role

  Scenario: A duplicate email is refused
    Given the admin creates a "OPERATOR" account for "Hugo Pires"
    When the admin creates a "TECHNICIAN" account with the email of "Hugo Pires"
    Then the response is a problem detail with status 409
    And only one account has the email of "Hugo Pires"

  Scenario: An admin account cannot be created
    When the admin creates a "ADMIN" account for "Vera Lobo"
    Then the response is a problem detail with status 400
    And no account has the email of "Vera Lobo"

  Scenario: Only the admin can create accounts
    Given a user "Rui Almeida" with the "OPERATOR" role is logged in
    When the user tries to create a "TECHNICIAN" account for "Tomé Reis"
    Then the response is a problem detail with status 403
    And no account has the email of "Tomé Reis"
