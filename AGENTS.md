# BookedMR — Agent Instructions

## Project
- Internal Meeting Room Booking System.
- Monorepo: `frontend/`, `backend/`, `docs/`.
- Frontend: Angular, TypeScript.
- Backend: Java 21, Spring Boot 4, Spring Security, Spring Data JPA.
- Database: PostgreSQL 16, Flyway.
- Base package: `com.bookedmr.backend`.

## Workflow
- Read only files relevant to the assigned task.
- Inspect existing code before implementing changes.
- Follow existing architecture and naming conventions.
- Implement only the requested scope.
- Reuse existing components; avoid unnecessary abstractions.
- Do not change confirmed business rules.
- Ask before making ambiguous architectural decisions.
- Do not commit, push, or switch branches without approval.

## Backend
- Separate Controller, Service, Repository, Entity, and DTO responsibilities.
- Never expose JPA entities directly through REST APIs.
- Validate inputs and enforce authorization on the backend.
- Keep transaction boundaries explicit.
- Consider concurrency, race conditions, and rollback behavior.
- Avoid unnecessary dependencies and unrelated refactoring.

## Database
- PostgreSQL is the authoritative database.
- Never modify already-applied Flyway migrations.
- Schema changes require approval and a new migration.
- Keep Hibernate ddl-auto=validate.
- Never drop, truncate, reset, or clean existing databases.
- Never modify unrelated databases.
- Do not insert test data into the existing database without approval.
- Database integration tests require an approved isolated test database.

## Security
- Never expose or commit credentials, secrets, or .env files.
- Never log passwords, password hashes, or raw tokens.
- Never weaken authentication, authorization, or CSRF protection to pass tests.
- Use Spring Security and established cryptographic libraries.
- Preserve existing account, token, and session security rules.
- Audit logs must not contain sensitive information.
- Do not expose unrestricted audit update or delete operations.

## Testing
- Preserve existing tests and assertions.
- Add focused tests for new behavior and failure cases.
- Do not delete or weaken tests to make builds pass.
- Use the Maven Wrapper for backend builds.
- Run relevant tests, then regression tests when appropriate.
- Report actual test results; never claim unexecuted tests passed.

## Completion Report
Keep the final report concise:
1. Status: PASS, PARTIAL, or BLOCKED.
2. Changed files and purpose.
3. Actual build and test results.
4. Security concerns, limitations, and remaining work.

Do not reproduce full source files in the final report.

## Project Documentation

- Read docs/DEVELOPMENT_STATUS.md for current task status.
- Read docs/PROJECT_CONTEXT.md when architecture context is needed.
- Read only relevant sections of docs/BUSINESS_RULES.md.
- Do not read all documentation or scan the entire repository
  unless necessary for the assigned task.
- Prefer targeted file reads and searches.
- Do not implement pending or unconfirmed requirements.
- Update development status only when explicitly requested.
