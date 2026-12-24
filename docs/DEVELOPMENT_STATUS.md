# BookedMR — Development Status

Last updated: 2026-12-24

## Current Focus

M01 Authentication backend is complete at 16/16 (100%). The M01 Angular
frontend has reached the FE-12 automated verification checkpoint on `main`.
The changes await review. M02–M08 remain outside this checkpoint.
See the [authentication API contract](M01_AUTH_API.md).

### M01 frontend checkpoint, 2026-12-24

- FE-10.6 and FE-10.7 passed automated verification. Password change and
  browser invalidation share one exclusive Web Lock. A necessary access
  refresh runs first. Cleanup continues after view destruction. Incorrect
  current passwords leave the session valid. Reset revokes only the token
  owner's sessions. The browser rechecks its session when leaving a
  successful reset, without assuming the two accounts are the same.
- FE-11 passed automated verification. Initial navigation waits for one
  cookie-based restoration attempt if a generation marker exists. Tokens
  are never persisted in web storage. The account menu supports password
  change and current-session logout. Generation checks, tab events, a
  deadline timer and protected 401 handling prevent use of stale sessions.
  Failed mutations are not automatically retried.
- FE-12 passed 397 frontend tests across 22 files with zero failures.
  Application and spec TypeScript checks, production build and
  `git diff --check` passed. Deterministic concurrency tests use controllable
  locks, channels and HTTP responses.
- The guarded `./test-backend.sh` run passed 166 tests in 24 suites with
  zero failures, errors or skips, including 5 AuthenticationIT cases.
  Flyway validated nine migrations in `bookedmr_test_db`. No development
  database or real Admin operation was performed.
- Headless Chrome passed 10 smoke scenarios against the production build
  with simulated HTTP responses. These covered guest redirect, login,
  reload, a second mobile-sized tab, cross-tab logout, change, forgot,
  reset isolation and leaving reset for the same or a different account.
  Browser-to-Spring E2E, real HTTPS cookie handling, external mail delivery
  and cross-browser checks remain unverified.

## Git Checkpoint

The M01 backend completion branch `feature/m01-auth-completion` starts
at the verified AUTH-06 checkpoint `acf3253`. The final local checkpoint
includes AUTH-07–16, API documentation and tests. No push is planned.

AUTH-05 was committed and merged into `main`. At the verified implementation
checkpoint `8c8307e`, `main` and `feature/auth-security` matched (0/0).
The AUTH-05 documentation checkpoint `73a0797` was the baseline for
`feature/auth-bootstrap`. AUTH-06 implementation checkpoint `cb105c1`
preceded the AUTH-06 documentation checkpoint.

## Project Baseline

- Requirement gathering is complete with 60/60 decisions collected.
- D01–D24 are confirmed for development. Company production approval is pending.
- Angular and Spring Boot are initialized.

## Authentication Roadmap

| ID | Task | Status |
|----|------|--------|
| AUTH-01 | Environment & Dependencies | PASS |
| AUTH-02 | Package Structure | PASS |
| AUTH-03 | Entity & Enum Mapping | PASS |
| AUTH-04 | Repository Layer | PASS (`4c9f230`) |
| AUTH-05 | Security Foundation | PASS (`8c8307e`) |
| AUTH-06 | First Admin Seeding | PASS |
| AUTH-07 | Account Invitation & Activation | PASS |
| AUTH-08 | Login & Account Lock | PASS |
| AUTH-09 | JWT Access Token | PASS |
| AUTH-10 | Session & Refresh Token | PASS |
| AUTH-11 | Logout & Revocation | PASS |
| AUTH-12 | Forgot & Reset Password | PASS |
| AUTH-13 | Change Password | PASS |
| AUTH-14 | Admin Unlock | PASS |
| AUTH-15 | Integration Testing | PASS |
| AUTH-16 | Git Checkpoint | PASS |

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
generator with SHA-256 hashing. AUTH-09 replaced temporary HTTP Basic. CSRF protection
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

## AUTH-06 First Admin Seeding

[D24](BUSINESS_RULES.md#first-admin-seeding) replaces the previous CLI roadmap.
The retired validation-only CLI passed 139 database-independent tests before removal.

| Revised step | Status |
|---|---|
| AUTH-06.1 Business rules and architecture | PASS |
| AUTH-06.2 Remove obsolete bootstrap components | PASS |
| AUTH-06.3 Prepare approved identity and hash | PASS, operator confirmed local preparation |
| AUTH-06.4 Implement Flyway V8 | PASS, generated SQL reviewed against the template |
| AUTH-06.5 Integration and security verification | PASS on isolated test and development databases |
| AUTH-06.6 Documentation and Git checkpoint | PASS |

| Preparation | Status |
|-------------|--------|
| PREP-01 | PASS |
| PREP-02 | PASS |
| PREP-03 | PASS |
| PREP-04 | PASS through 04.8, isolated PostgreSQL schema verified |
| PREP-05 | Source inspection and implementation plan complete |

### PREP-04 database preparation

- Operator-reported checks through 04.5 covered the empty test database,
  HBA isolation from 10 other databases and 5/5 connectivity checks.
  IPv6 remains unavailable. No server configuration changed.
- 04.6 uses the test-only `integration` profile in `BootstrapSchemaIT`.
  This explicit context skips Boot configuration imports and auto-configuration.
  Flyway and Hibernate share one guarded source. Each connection checks its
  database and both role identities in a read-only transaction before use.
- The development shell lacked `DB_PASSWORD`. Spring resolved the password
  through the existing configuration when launched from `backend/`.
  No development credential is needed for the integration profile.
  A read-only development transaction verified the database and role,
  successful V1–V7 history, current version V7 and 19 public tables.
- From `backend/`, run only after providing `TEST_DB_PASSWORD` through the
  environment or a mode 600 file named `TEST_DB_PASSWORD` in the operator's
  private BookedMR-security directory under their home directory. The file
  contains the exact value without a trailing newline.

```sh
TEST_DB_URL=jdbc:postgresql://127.0.0.1:5432/bookedmr_test_db \
TEST_DB_USERNAME=bookedmr_test_app \
./mvnw -Dtest=BootstrapSchemaIT test
```

- 04.6 passed after the operator updated the private credential file.
  The live read-only guard verified the database, current user and session
  user before migration. The public schema initially contained zero tables.
- 04.7 passed. Flyway applied all seven unchanged migrations exclusively
  to `bookedmr_test_db` and validated V1–V7 successfully.
- 04.8 passed. The schema test verified 18 business tables plus Flyway
  history, 63 named constraints, 25 named indexes, `btree_gist` and Hibernate
  validation of seven entities. The only business row was the default
  120-minute quota effective 2000-01-01. No users or Admins were seeded.
- 130 tests passed with zero failures, errors or skips across two runs.
  The first included 128 database-independent tests (five guard tests)
  and one real blocklist smoke test with Mockito loaded at JVM startup.
  The separate guarded schema integration test passed. The development
  context test was excluded to avoid development database writes.

### D24 seed preparation and verification

The test-only `PrepareSeed` utility validates the operator-approved profile,
domain allowlist and hidden password against the configured real blocklist.
It checks the Argon2id hash before creating a mode 600 migration under
`backend/dev-seed/`. Keep the generated file private. It intentionally embeds
the development/test hash. It must never ship in the production artifact.
The application continues to use its existing V1–V7 classpath migrations.

Only run the guarded integration command above after preparing V8. The
runner adds the separate filesystem location for the test database only.
The template checks the server, database and roles, then locks user writes
before checking eligibility. The test migration cannot run on development.

The database-independent suite passed 134 tests with zero failures, errors
or skips. Seven CLI tests were retired, four profile validation tests were
retained and two tests were added for startup delegation and seed isolation.
The latest regression run included the real blocklist smoke test for
135 total passes, zero failures, errors or skips. The offline application
JAR contained V1–V7 and excluded the seed, preparation utility and retired CLI.
The generated V8 matched the template and expected Argon2id parameters.
Its mode was 600. The private file is ignored by Git. The application JAR
was checked again and contains neither the migration nor the seed hash.

#### Local integration verification

On 2026-12-22 at 16:36:21 the local `BootstrapSchemaIT` run passed on
PostgreSQL 16.16 in `bookedmr_test_db`. Surefire recorded one test with
zero failures, errors or skips. Together with the 135 regression and
blocklist tests, the 17 reports cover 136 passing tests.

- The V7 starting state confirms the pre-migration cases ran. The test
  rejected a case-insensitive employee email conflict and an inactive Admin.
  A redacted SQL copy with an invalid audit outcome triggered a constraint
  failure. The test rolled back to a savepoint and verified all three
  tables were empty. This did not simulate a failed Flyway history write.
- Flyway applied V8, validated all eight migrations and applied zero
  migrations on a second call in the same process. Hibernate validated
  all seven entity mappings.
- Exactly one ACTIVE Admin matched the prepared email and Argon2id hash.
  The test checked lifecycle timestamps, null creator and status actor,
  zero failed attempts, no lock or last failure, and a single linked M01
  success audit with null actor and metadata. A second seed attempt
  rejected the active Admin. The negative fixtures used a redacted hash.
- Password matching took place during offline preparation. The database
  assertion compared the stored hash to the migration value. No login
  or full application restart was tested by this integration run.

#### Development provisioning

The approved D24 amendment reserves V8 for the isolated test database and
V9 for the next shared migration. Development retains V7. Its one-time
transaction requires a read-only preflight, validated backup and locked
eligibility check. It never executes V8 or changes Flyway history.

The operator confirmed the development database and role, V1–V7 checksums,
absence of an Admin or duplicate email, and validation of the private
backup. The transaction committed. The operator verified the Admin, login
security and audit records, Hibernate validation and application startup.
`GET /api/health` returned HTTP 200 with status `UP`.

The local launcher reported `clset: command not found`, so Bash continued
without the intended `-eu` safeguards. Java completed its checks successfully.
The ignored launcher was corrected to `set -eu` and checked with `bash -n`.
Provisioning and the 136 previously passing tests were not rerun.
Production credential provisioning requires separate approval.

## AUTH-07–16 backend verification

- Invitations, resend, activation, login, persistent failed attempts and
  locking use transactional services. Token flows lock the user before
  reading mutable token state and flush revocations before replacements.
- Signed JWTs use a live role and session check. Refresh rotation retains
  used tokens. Reuse revokes the affected session. Logout, password reset,
  password change, login lock and Admin unlock follow the M01 rules.
- The API uses a masked CSRF header, secure HttpOnly cookies and JSON
  errors. The former Basic authentication tests now assert Bearer behavior.
- Final Maven regression on 2026-12-23 passed **160 tests** with zero
  failures, errors or skips, including real blocklist, Spring context,
  repository, lifecycle, concurrency, schema, security and isolation checks.
  Mockito was loaded as a JVM agent for the run.
- The guarded PostgreSQL runner validated the existing eight migrations.
  No migration was necessary. No Admin provisioning, development writes
  or production access occurred. Development remains at V7 and the isolated
  test database at V8. V9 remains available for the next shared migration.
- The HTTP test uses MockMvc with actual security filters, JPA and PostgreSQL.
  It checks invitations and rate limits, activation, single-use tokens,
  login, two sessions, refresh replay, logout, lock, recovery, unlock,
  password change, revocation and audit. It flushes and clears persistence
  state between requests inside a rollback-only fixture. It explicitly
  invokes mock delivery callbacks to avoid committing a fixture.
- Two PostgreSQL transactions contended on the same recovery account.
  The second reached the expected lock timeout (SQLSTATE 55P03). Both
  rolled back and no reset token remained. Load testing remains pending.
  Actual external delivery was not exercised.

The V8 results above are historical. The current isolated test baseline
includes the shared V9 username migration. Run `./test-backend.sh` from the
repository root using the approved isolated test fixture, original private
V8 file, private test credential file and approved local blocklist. The
script runs the Maven Wrapper and uses the guarded test database only.

## Known Limitations

- No real email provider or production signing key is configured by this
  change. Provision the external key and approved mail provider before
  deployment. See the API contract for the required operator configuration.
- Live browser integration, production delivery, production configuration
  and global or IP rate limits remain pending.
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
