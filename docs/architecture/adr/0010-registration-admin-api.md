# ADR 0010: Guest registration through the Keycloak Admin API

**Status:** proposed  
**Date:** 2026-11-10

## Context

Only guests with an active stay can register, using an email, a password and a stay code. Keycloak's standard registration does not know about stays.

## Decision

The SPA posts the form to the backend. `accounts` validates the stay, creates the user and GUEST role through the Admin API with a service client, then stores the guest. If that insert fails, it deletes the Keycloak user.

The same client creates staff and hotel manager accounts for the admin (RIA-1148), with no extra permission: `manage-users` already covers it. The user is created disabled, given its one role from a server-side allowlist, then enabled, and deleted if a step fails, so what is left over can never log in. The project has no SMTP to send an invitation, so the backend generates a temporary password (`SecureRandom`, about 116 bits), returns it once to the admin and neither stores nor logs it; Keycloak keeps its hash and makes the user change it at the first login. Until then the admin knows it, and it does not expire.

## Alternatives considered

- Custom Keycloak SPI: native form, but business logic moves into a JAR inside Keycloak, away from our coverage and tied to its version.
- Open registration with the code entered later: creates accounts for non-guests, contradicting the access rule.

## Consequences

- The access rule stays in tested application code.
- The backend briefly handles the password and must never store or log it.
- A crash between the two steps can leave an orphan Keycloak user, so a registration that finds an existing user with no local guest must reuse that user.
