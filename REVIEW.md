# Review Guidelines

This app moves customer money. Review changes with that in mind.

## Critical areas
- `src/main/java/com/example/bankapp/service/AccountService.java`: every method that changes a balance must run in a single `@Transactional` boundary, so a failure part-way through cannot debit one account without crediting the other.
- Any amount coming from a request must be validated as strictly positive before it is used.
- Limits (daily transfer limits, minimums, fees) must match what the UI tells the customer, including at the exact boundary value.

## Security
Apply every rule in `SECURITY.md` (secure coding standards) and cite the rule when a finding violates it.
- User-supplied text (usernames, memos, descriptions) must never be rendered with `th:utext`; use `th:text`.
- Controllers must only act on the account of the authenticated user.

## Ignore
- `kubernetes/`, `helm/`, `GitOps/` and `images/` do not need review unless the PR is about deployment.
