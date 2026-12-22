# BookedMR — Development Status

Last updated: 2026-12-22

## Current Focus

Phase: Backend Development
Module: M01 Authentication
Next task: AUTH-04 Repository Layer

## Git Checkpoint

Branch: main
Verified checkpoint: 434b7ca
Commit: feat(auth): implement authentication entities and unit tests

Local and remote were synchronized at this checkpoint.

## Project Baseline

- Requirement gathering: 60/60 decisions collected.
- Final decisions: D01-D06 confirmed.
- Company production approval: pending.
- Angular and Spring Boot initialized.
- PostgreSQL connection verified.
- Flyway migrations V1-V7 applied.
- 18 business tables created.
- Health endpoint available at GET /api/health.

## Authentication Roadmap

| ID | Task | Status |
|----|------|--------|
| AUTH-01 | Environment & Dependencies | PASS |
| AUTH-02 | Package Structure | PASS |
| AUTH-03 | Entity & Enum Mapping | PASS |
| AUTH-04 | Repository Layer | NEXT |
| AUTH-05 | Security Foundation | PENDING |
| AUTH-06 | First Admin Bootstrap | PENDING |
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

## Test Baseline

Developer-reported regression results:

| Test Class | Tests |
|------------|------:|
| BackendApplicationTests | 1 |
| UserLoginSecurityTests | 10 |
| AccountActivationTokenTests | 16 |
| PasswordResetTokenTests | 16 |
| AuthSessionTests | 15 |
| RefreshTokenTests | 20 |
| AuditLogTests | 15 |
| Total | 93 |

Reported result: 93 passed.

Run tests to verify the current baseline before
claiming a new test result.

## Next Task: AUTH-04

Create the following repositories:

- UserRepository
- UserLoginSecurityRepository
- AccountActivationTokenRepository
- PasswordResetTokenRepository
- AuthSessionRepository
- RefreshTokenRepository
- AuditLogRepository

Implementation must follow a separately approved
task specification.

## Known Limitations

- Authentication services are not implemented.
- JWT issuance and validation are not implemented.
- Argon2 runtime behavior is not verified.
- Repository persistence tests are pending.
- Database constraint and concurrency testing is incomplete.
- Audit JSONB persistence is not verified.
- Audit metadata protection is shallow.
- Audit append-only enforcement is incomplete.
- Health endpoint automated tests are pending.
- Database backup and restore verification is incomplete.
- Isolated integration test database is not configured.
- Production security and deployment are not ready.

## Status Update Rules

- Update status only after verified task completion.
- Record actual build and test results.
- Preserve unresolved limitations.
- Do not mark unexecuted tests as passed.
- Do not advance to the next task without approval.
