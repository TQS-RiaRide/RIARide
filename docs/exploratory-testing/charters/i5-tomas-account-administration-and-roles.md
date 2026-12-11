# Charter: account administration and live sessions

## Charter

| Field | Value |
|---|---|
| Mission | Explore **an admin changing other people's accounts: roles, deactivation and reactivation, while those people are logged in** using **the admin page, the affected users in other browsers and their tokens against the API** to discover **access that outlives a change, accounts that can be locked out for good and personal data shown to the wrong role** |
| Tester | Tomás |
| Iteration | I5 |
| Timebox | 60 minutes |
| Jira task | [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Stories and business rules | RIA-113, RIA-86, RIA-1123; BR1 |

**Why this area.** Account administration (RIA-113) is the newest role-related feature and changes Keycloak through the Admin API, so it crosses two systems. A token already issued keeps working until it expires, which no automated test follows over time.

**Areas and risks to cover**

- Deactivating a user who is logged in: what they can still do in the open page and with their token, and for how long.
- Giving and taking staff roles (operator, technician, hotel manager) while the user is logged in: the menu, the workspaces and the API, before and after a new token.
- Whether an admin can remove their own admin role or deactivate themself, or leave the platform with no admin.
- Search and the account list: what personal data each row shows, and that no other role can reach the list (RIA-1123).
- A guest account's roles, which this page should not change, and a hotel manager with no hotel.

**Out of scope.** Guest sign-up and the stay code (I3 sessions), and the backoffice's other panels.

**Setup**

- Build: `dev` at the start of the session
- Environment: local Compose stack, `docker compose -f infra/compose.yaml --profile app up -d --build`, after `infra/keycloak/backend-client-secret.sh`
- Users and data: synthetic users from `infra/keycloak/create-dev-users.sh` (admin, operator, technician, hotel managers, guest)
- Tools: one browser profile per user; tokens from the `riaride-dev-cli` client, as the script prints, and `curl` against the API; Keycloak's admin console to compare

## Session sheet

The same sheet is posted as a comment on the Jira task, which is where the team reads it.

```
Charter:
Tester / date / duration:
Build (commit) and environment:
What I covered:
Notes and observations:
Bugs opened: RIA-…
Test gaps (new tests): …
Questions for the Product Owner:
```

## Debrief

Filled in after the session, with another member or at the iteration review.

| Field | Value |
|---|---|
| Session notes | <link to the Jira comment> |
| Time spent on the charter / off it / on setup | <for example, 40 / 5 / 15 min> |
| Bugs | RIA-<n> (<one line>) |
| New automated tests | <test class or PR> |
| Open questions | <for the Product Owner, or "none"> |
| Next charter | <area worth exploring next iteration, or "none"> |
