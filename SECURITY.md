# Security Policy

## Reporting a vulnerability
Do not open a public issue. Email the security team at security@example.com with steps to reproduce. We acknowledge reports within 2 business days and aim to ship a fix for critical issues within 7 days.

## Secure coding standards
Every change to this app must meet these standards. Reviewers (human or Devin Review) should treat a violation as a blocking finding.

### Output encoding
- Render user-supplied text (usernames, memos, descriptions) with `th:text`. `th:utext` is only allowed for static, developer-authored markup.

### Input validation
- Validate every request parameter on the server, even when the form already restricts it.
- Monetary amounts must be strictly positive and use `BigDecimal`.
- Free-text fields must enforce a maximum length on the server that matches the form (`memo`: 140 characters) before anything is saved.

### Money movement
- A balance change and its transaction record must commit or roll back together (`@Transactional`).
- Limits that depend on prior activity (daily caps) must lock the account row, so concurrent requests cannot both pass the check.

### Authentication and authorization
- Controllers act only on the authenticated user's account; never take an account id or owner username from the request.
- Do not add new endpoints to `permitAll()` without a security review.
- Do not weaken CSRF protection on state-changing forms.

### Secrets and data
- No credentials, API keys or tokens in source, tests or fixtures; read them from environment variables.
- Never log passwords, full account numbers or memo contents.

## Supported versions
Only the latest release on the `DevOps` branch receives security fixes.
