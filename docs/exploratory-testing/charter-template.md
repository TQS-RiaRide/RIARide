# Charter: <short title>

Copy this file to `charters/i<n>-<member>-<topic>.md` and fill in the charter before the session. The session sheet is filled in during and right after the session. Process: [README](README.md).

## Charter

| Field | Value |
|---|---|
| Mission | Explore **<target>** with **<resources>** to discover **<information>** |
| Tester | <first name> |
| Iteration | I<n> |
| Timebox | 60 minutes |
| Jira task | [RIA-<n>](https://riaride.atlassian.net/browse/RIA-<n>) |
| Stories and business rules | RIA-<n>, BR<n> |

**Why this area.** <the risk: a recent or complex story, a business rule with time or money in it, an integration, a bug that came back, a part with few automated tests>

**Areas and risks to cover**

- <state or input to try, and what could go wrong>
- <...>

**Out of scope.** <what this session does not cover, so it stays within 60 minutes>

**Setup**

- Build: <branch or commit>
- Environment: <for example, `docker compose -f infra/compose.yaml --profile app --profile sim up -d --build`, or staging>
- Users and data: synthetic only (users from `infra/keycloak/create-dev-users.sh`, Stripe test mode, fictional hotels and guests)
- Tools: <browser, keyboard only, screen reader, `curl` or REST client, `mosquitto_sub`, database client, logs>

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
