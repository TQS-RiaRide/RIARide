# Charter: a whole stay on staging

## Charter

| Field | Value |
|---|---|
| Mission | Explore **a guest's whole stay on the deployed staging environment, from check-in to check-out, with the hotel and the operator alongside** using **staging with its representative data, the three roles in separate browsers and Stripe test mode** to discover **what breaks or looks wrong only once deployed, before the final tag and the demo** |
| Tester | Martim |
| Iteration | I5 |
| Timebox | 60 minutes |
| Jira task | [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Stories and business rules | RIA-51, RIA-87, RIA-1106; BR1, BR2, BR4, BR5, BR9 |

**Why this area.** The presentation shows the deployed MVP, not a local stack. Staging differs from Compose on a laptop: the edge proxy, TLS with a self-signed certificate, Keycloak under `/auth`, the images built by CI and the data seeded there. The other sessions run locally.

**Areas and risks to cover**

- The hotel manager registers a stay and sees it in the backoffice list, also from a second browser (RIA-1106); the guest signs up with its code and logs in through `/auth`.
- Buying each pass type with Stripe's test cards, a declined card, and the deposit shown (BR2, BR5); activation on the first trip (BR4).
- A stay pass and check-out: what the guest sees on the check-out day and after it ends (BR9).
- The operator's fleet and tickets while the guest rides; the KPIs and technical metrics with staging's data.
- Anything that differs from the local stack: links, redirects after login and logout, mixed content, the language kept across Keycloak, slow first loads.

**Out of scope.** Load (k6) and the production environment.

**Setup**

- Build: the latest `main` deployed to staging by `publish.yml`
- Environment: staging, `https://<vm-hostname>:8443`, reached over eduroam or the university VPN (`infra/deploy/README.md`)
- Users and data: the synthetic users and representative data on staging; Stripe test mode with its test cards
- Tools: three browser profiles (guest, hotel manager, operator); the `Logs` workflow for the backend's logs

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
