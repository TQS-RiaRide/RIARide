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

**Run by Tomás, AI-assisted.** An AI gave the step-by-step; Tomás ran every step in Brave, with one profile per user. Build: `main` at `61275173`; local Compose stack with `--profile app --profile sim` and the demo data. It was shorter than the 60 minutes of the charter.

| Field | Value |
|---|---|
| Session notes | [RIA-142, comment of 21 December](https://riaride.atlassian.net/browse/RIA-142?focusedCommentId=10243) |
| Time spent on the charter / off it / on setup | 18 minutes (01:30 to 01:48 UTC); setup not recorded |
| Bugs | HIGH: [RIA-4181](https://riaride.atlassian.net/browse/RIA-4181) (a demoted or deactivated admin keeps admin rights until the token expires, and can leave the platform with no admin). MEDIUM: [RIA-4182](https://riaride.atlassian.net/browse/RIA-4182) (a deactivated user keeps API access for up to about 5.5 minutes) and [RIA-4183](https://riaride.atlassian.net/browse/RIA-4183) (a guest account can be given staff roles). LOW: [RIA-4184](https://riaride.atlassian.net/browse/RIA-4184) (tickets left with a former technician), [RIA-4185](https://riaride.atlassian.net/browse/RIA-4185) (focus and button names), [RIA-4186](https://riaride.atlassian.net/browse/RIA-4186) (ADMIN with no confirmation) and [RIA-4187](https://riaride.atlassian.net/browse/RIA-4187) (search) |
| New automated tests | None yet. The gaps are listed in the session notes and in the bugs |
| Open questions | Five, for the Product Owner, in the session notes: access after a deactivation, whether a guest can also be staff, the open tickets of a former technician, a confirmation for ADMIN, and always keeping one active admin |
| Next charter | None |
