# BookedMR — Development Status

Last updated: 2026-12-23

## Current Focus

M01 Authentication progress is 6/16 tasks complete (37.5%).
AUTH-06 First Admin Seeding is complete. Next is AUTH-07 Invitation &
Account Activation.

## Git Checkpoint

AUTH-05 was committed and merged into `main`. At the verified implementation
checkpoint `8c8307e`, `main` and `feature/auth-security` matched (0/0).
The AUTH-05 documentation checkpoint `73a0797` was the baseline for
`feature/auth-bootstrap`. AUTH-06 implementation checkpoint `cb105c1`
precedes this final documentation checkpoint.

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
| AUTH-07 | Account Invitation & Activation | NEXT |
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

## Known Limitations

- Authentication services and JWT issuance and validation remain pending.
- Repository persistence, write, constraint enforcement and concurrency
  tests remain pending on the verified isolated database.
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
