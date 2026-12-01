# Jenkins -> GitHub Actions migration (PAR-41)

`Jenkinsfile` and `vars/` stay in place for side-by-side parity. The full stage,
shared-library and credential mapping is in `pipeline-map.json`.

## CI: `.github/workflows/ci.yml`

Triggers: push to `DevOps`, `pull_request`, `workflow_dispatch` (input `docker_tag`, default: commit SHA).

| Job | Replaces |
|---|---|
| `build` | Maven verify (new; tests use the H2 `test` profile) |
| `security` | Trivy: Filesystem scan |
| `dependency-check` | OWASP: Dependency check |
| `sonarqube` | SonarQube: Code Analysis + Code Quality Gates |
| `docker-build` | Docker: Build Images |
| `e2e` | E2E: Cypress smoke suite (calls `e2e.yml` via `workflow_call`) |
| `docker-push` | Docker: Push to DockerHub (push to `DevOps` / dispatch only) |
| `post-success` | `post { success }`: archive `*.xml`, trigger BankApp-CD |

## Secrets and variables

| Jenkins | GitHub |
|---|---|
| `docker` credential | `DOCKERHUB_USERNAME`, `DOCKERHUB_TOKEN` secrets |
| `Sonar` server | `SONAR_HOST_URL`, `SONAR_TOKEN` secrets (job skips with a warning if unset) |
| — | `NVD_API_KEY` secret (optional, speeds up Dependency-Check) |
| `madhupdevops` literal | `DOCKERHUB_NAMESPACE` variable (defaults to `madhupdevops`) |

## CD trigger

TODO(PAR-40): `post-success` runs `gh workflow run cd.yml -f docker_tag=...` when
`cd.yml` exists; until then it sends a `repository_dispatch` of type `bankapp-cd`.

## Verify locally

```bash
actionlint
act push -W .github/workflows/ci.yml -j build    -P ubuntu-latest=catthehacker/ubuntu:act-latest --artifact-server-path /tmp/act-artifacts
act push -W .github/workflows/ci.yml -j security -P ubuntu-latest=catthehacker/ubuntu:act-latest
```
