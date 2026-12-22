# BookedMR — Development Status

Last updated: 2026-12-22

## Current Focus

M01 Authentication progress is 5/16 tasks complete (31.25%).
The next task is AUTH-06 First Admin Bootstrap.

## Git Checkpoint

AUTH-05 was committed and merged into `main`. At the verified implementation
checkpoint `8c8307e`, `main` and `feature/auth-security` matched (0/0).
Local `main` was 4 commits ahead of `origin/main`.

## Project Baseline

- Requirement gathering is complete with 60/60 decisions collected.
- D01–D08 are confirmed for development. Company production approval is pending.
- Angular and Spring Boot are initialized.

## Authentication Roadmap

| ID | Task | Status |
|----|------|--------|
| AUTH-01 | Environment & Dependencies | PASS |
| AUTH-02 | Package Structure | PASS |
| AUTH-03 | Entity & Enum Mapping | PASS |
| AUTH-04 | Repository Layer | PASS (`4c9f230`) |
| AUTH-05 | Security Foundation | PASS (`8c8307e`) |
| AUTH-06 | First Admin Bootstrap | NEXT |
| AUTH-07 | Account Invitation & Activation | PENDING |
| AUTH-08 | Login & Account Lock | PENDING |
| AUTH-09 | JWT Access Token | PENDING |
| AUTH-10 | Session & Refresh Token | PENDING |
| AUTH-11 | Logout & Revocation | PENDING |
| AUTH-12 | Forgot & Reset Password | PENDING |
| AUTH-13 | Change Password | PENDING |
| AUTH-14 | Admin Unlock | PENDING |
| AUTH-15 | Integration Testing | PENDING |
| AUTH-16 | Git Checkpoint | PENDING |

## Completed Entities

- User
- UserLoginSecurity
- AccountActivationToken
- PasswordResetToken
- AuthSession
- RefreshToken
- AuditLog

## Completed Enums

- UserRole
- UserStatus
- ActivationTokenPurpose
- AuditModule
- AuditOutcome

## AUTH-05 Security Foundation

The backend uses Argon2id for password hashing and a secure random token
generator with SHA-256 hashing. HTTP Basic is temporary. CSRF protection
remains enabled. Security failures return minimal JSON for HTTP 401 and 403.
See [M01 password rules](BUSINESS_RULES.md#password) for D07 and D08.

### Developer-reported verification

- Full regression with Flyway enabled passed all 124 tests with 0 failures,
  0 errors and 0 skipped.
- The real blocklist smoke test passed separately (1 test).
- PostgreSQL 16.16 had 19 tables. Flyway validated all 7 migrations and
  confirmed schema V7 was current. Hibernate validation and application
  context startup passed.
- Runtime HTTP checks passed. `GET /api/health` returned 200. Regular and
  AJAX unauthorized requests both returned 401 with the expected JSON.
  Only the regular response included the Basic challenge.
- A database backup was created and its archive listing validated.
  An actual restore has not been tested.

## Known Limitations

- Authentication services and JWT issuance and validation remain pending.
- Tests for repository persistence, database writes, constraints and concurrency
  require an approved isolated test database, which is not yet configured.
- Audit JSONB persistence is unverified. Metadata protection is shallow
  and append-only enforcement is incomplete.
- Mockito dynamic-agent maintenance is pending.
- Production security and deployment are not ready.

## Status Update Rules

- Update status only after verified task completion.
- Record actual build and test results.
- Preserve unresolved limitations.
- Do not mark unexecuted tests as passed.
- Do not advance to the next task without approval.
