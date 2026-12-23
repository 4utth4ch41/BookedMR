# BookedMR — Business Rules

## Baseline

Based on project requirement decisions Q001-Q060
and final decisions D01-D24.

Confirmed for project development.
Company production approval is pending.

If a rule is ambiguous or missing, request clarification.
Do not invent or silently change business rules.

## M01 — Authentication

### Account Activation
- M01-CR-01 requires username and password for login. Email login is disabled.
- Admin invitations require a unique username and a unique company email.
  Keep email for activation delivery and password recovery.
- Usernames are immutable and case-insensitively unique. Allow 3–30 ASCII
  letters, digits, periods, underscores or hyphens. Reject whitespace and
  normalize to lowercase with `Locale.ROOT`.
- No public self-registration.
- Admin creates and invites accounts.
- Employees set their own passwords through activation.
- Activation tokens expire after 24 hours.
- Tokens are single-use.
- Opening an activation link must not consume the token.
- Only Admin can resend activation invitations.
- Resend cooldown: 60 seconds.
- Maximum 5 resends per account per rolling 24 hours.
- Initial invitation is excluded from the resend limit.
- New tokens revoke previous unused tokens.
- Rejected resend requests must preserve existing tokens.

### Password
- D07 requires 15–128 Unicode code points, inclusive.
- No mandatory character composition rules.
- Preserve Unicode, case and all spaces, including leading and trailing spaces.
  Never trim or truncate a password.
- Check length first, then reject exact whole-password matches in a local
  blocklist of common and unsafe passwords.
- Reject password validation when the checker is unavailable or the
  blocklist is missing, unreadable or empty.
- Never store plaintext passwords.
- Password changes require the current password.
- Employees can request password reset by email.
- Reset tokens expire after 30 minutes.
- Reset tokens are single-use.
- New reset tokens revoke previous unused reset tokens.
- Reset request cooldown: 60 seconds.
- Maximum 5 reset requests per account per rolling 24 hours.

#### D08 — Local password blocklist

Development V1 uses SecLists `100k-most-used-passwords-NCSC.txt` stored
outside the repository. Local inspection found 99,840 lines, 99,839 unique
nonempty entries and 331 entries eligible under D07. The dataset source
revision is unverified.

Set `bookedmr.security.password.blocklist` or the environment variable
`BOOKEDMR_SECURITY_PASSWORD_BLOCKLIST` to the filesystem path of an approved
local file readable by the backend. Use UTF-8 without a byte order mark and
one complete password per line. Empty lines are ignored. The backend loads
the file once at startup. Restart after replacing the file or correcting
configuration or permissions.

### Login Protection
- Lock accounts after 5 consecutive failed login attempts.
- No automatic unlock.
- Only Admin can unlock accounts.
- Successful login resets the failed attempt counter.
- Admin unlock resets the counter.
- Locked accounts cannot log in. Locking revokes all existing sessions.
- ACTIVE accounts may reset passwords while locked. Reset preserves the
  login lock until an Admin unlocks the account.
- Login lock is separate from account lifecycle status.

### Sessions
- JWT access token lifetime: 15 minutes.
- Maximum session lifetime: 8 hours from login.
- No sliding session expiration.
- Access tokens must not outlive their sessions.
- Refresh token rotation is required. Audit reuse of a rotated token
  and revoke only the associated session.
- Use an externally provisioned signing key and in-memory Bearer access
  tokens. Keep refresh credentials in a Secure, HttpOnly, SameSite=Strict
  cookie and require CSRF protection on every unsafe request.
- Multiple concurrent device sessions are allowed.
- Logout revokes only the current session.
- Password change and reset revoke all sessions.
- Suspension and deactivation revoke all sessions.
- Reactivated accounts must log in again.

### Invitation and reset delivery

- Fail closed if the delivery provider is unavailable.
- Dispatch after commit. Audit delivery failures separately and allow
  manual resend under the same cooldown and quota.

### First Admin seeding

#### D24 — Flyway seed for development and testing

- Option A replaces the bootstrap CLI. Reserve the explicitly selected V8
  migration for the isolated test database. Keep it outside the application
  artifact and default Flyway locations.
  There is no bootstrap CLI, public endpoint or automatic production seed.
- Only the approved development/test identity and a verified Argon2id hash
  may be hardcoded in this migration. Treat the hash as sensitive. Never
  store the plaintext password. Production provisioning requires separate
  approval. Never apply test V8 to development or production.
- Apply D05, D07, D08, D13 and D18 during offline preparation. Confirm the
  hidden password exactly, check the real blocklist and verify the encoded
  value with the existing encoder before writing V8.
- Serialize user writes before checking for an Admin in any status or a
  case-insensitive email conflict. Reject either conflict. Never change or
  promote an existing user.
- Insert one ACTIVE ADMIN without activation, with D11 timestamps and null
  creator and status actor. Create the unlocked login record with zero failed
  attempts and the M01 success audit in the same PostgreSQL transaction.
- Record `FIRST_ADMIN_SEEDED` for `USER` with the generated ID, null actor,
  `SUCCESS` outcome and no sensitive metadata. Roll back all three inserts
  on failure. Use sanitized diagnostics. Test Flyway history prevents
  reseeding on restart.

##### Approved development exception

Only for `bookedmr_db` as `bookedmr_app` on the approved local server,
use a one-time transaction outside Flyway with the same approved identity
and verified hash. First verify the database and role, V1–V7 checksums,
absence of any Admin and no matching email in a read-only session. Require
a validated private backup before writing. Recheck eligibility under a
user table lock and verify the three linked records before committing.
Normal startup never provisions an account.

The shared M01-CR-01 migration V9 follows V7 in development and private V8
in the isolated test database. It assigns `admin` to the First Admin and
`user-<id>` to other existing accounts. Do not create another V8, edit
migration history or relax the test guard. Test validation must continue
to resolve the original private V8.

#### Historical bootstrap rules and scope of supersession

D24 supersedes D09 and D23, the interactive bootstrap and retry flow in
D12/D20, the CLI advisory lock protocol in D14/D15 and the separate CLI
failure audits in D17. D21 operator controls apply to seed preparation
and execution. The former blanket credential prohibition below has only
the D24 development/test exception. All compatible requirements remain,
including eligibility, input validation, atomicity, isolation and recovery.
The historical provisioning note in D22 is resolved by PREP-04.

- First Admin creation requires a controlled process.
- Emergency recovery requires a controlled process.
- No public emergency unlock endpoint.
- No hardcoded credentials in SQL or source control.

#### D09 — Dedicated CLI (superseded)

An operator must explicitly invoke the dedicated bootstrap CLI. There is
no public bootstrap API. Normal startup never creates an Admin. Do not
provide a default Admin or hardcoded credentials.

#### D10 — No existing Admin

Bootstrap is allowed only if no user has the `ADMIN` role, regardless of
account status. Existing employees do not prevent bootstrap. Emergency
recovery uses a separate mechanism.

#### D11 — Initial status

- Create the first Admin with role `ADMIN` and status `ACTIVE` immediately.
  Only the first Admin skips the activation email.
- Set the required activation, password change and status change timestamps.
- Initialize failed login attempts to zero. Set `created_by` and
  `status_changed_by` to `null`.

#### D12 — Secure interactive input

- Fail closed if an interactive console is unavailable. Hide the password
  and confirmation as the operator types them. Require an exact match.
- Never accept passwords through arguments, environment variables or files.
  Never log plaintext passwords or secrets.
- Apply D07 and D08 using `PasswordValidator` and the Argon2id encoder.
  Clear mutable password buffers in a `finally` block.
- Require explicit final confirmation. The default is No.

#### D13 — Configurable email domain allowlist

- EMAIL-01 — Require a valid email format.
- EMAIL-02 — Limit the email address to 254 characters.
- EMAIL-03 — Require the domain to be on the configured allowlist.
- EMAIL-04 — Compare domains case-insensitively.
- EMAIL-05 — Match domains exactly. Subdomains require explicit entries.
- EMAIL-06 — Enforce case-insensitive uniqueness of the full email address.
- EMAIL-07 — Support multiple configured domains.
- EMAIL-08 — Block account creation if configuration is missing or invalid.
- EMAIL-09 — Apply the same policy to Admins and employees.
- EMAIL-10 — Never hardcode company domains.

Production domains require company approval.

#### D14 — PostgreSQL transaction advisory lock

- CON-01 — Use a PostgreSQL transaction-level advisory lock.
- CON-02 — Use the same lock key across all bootstrap processes.
- CON-03 — Acquire the lock before the final Admin eligibility check.
- CON-04 — Recheck whether any `ADMIN` exists after acquiring the lock.
- CON-05 — Create the user, login security record and success audit atomically.
- CON-06 — Roll back all account creation changes on failure.
- CON-07 — Release the lock on commit or rollback.
- CON-08 — Stop without creating an account if lock acquisition times out.
- CON-09 — Never hold the lock while waiting for console input.
- CON-10 — Test concurrency on an isolated real PostgreSQL database.

Advisory locks require cooperating writers.

#### D15 — Lock timeout and isolation

Use `READ COMMITTED` isolation. Wait at most 5 seconds for the lock and
abort without creating an account on timeout.

#### D16 — Atomic transaction

Write the user, login security record and success audit in one transaction.
Any failure rolls back all account creation changes.

#### D17 — Audit policy

- Use module `M01` and set `actor_user_id` to `null`.
- Record `SUCCESS` in the account creation transaction.
- When the database is available, record `FAILURE` or `DENIED` in a separate
  transaction. Audit errors must never mask the original failure.
- Exclude passwords, hashes, tokens and sensitive metadata. Report a
  sanitized error if the database is unavailable.

#### D18 — Profile validation

- Trim surrounding whitespace from both names and the email address.
  Require first and last names of 1–100 Unicode code points each.
- Normalize the email address to lowercase and apply D13.
- Preserve the exact password for D07 and D08 validation and encoding.
  Never trim, normalize or truncate it.

#### D19 — Duplicate employee email

Reject duplicate email addresses. Bootstrap must never promote, overwrite
or otherwise modify an existing user.

#### D20 — Input failure handling

Invalid input, password mismatch or cancellation ends the process. Sanitize
errors and clear password buffers. The operator may explicitly rerun the CLI.

#### D21 — Authorization

Restrict bootstrap to authorized operators through OS access controls and
protected server and database configuration. Never provide a bootstrap
master password or backdoor.

#### D22 — Isolated PostgreSQL test database

The approved isolated test database name is `bookedmr_test_db`.
Provisioning and verification are pending. Never run write or concurrency
tests on `bookedmr_db`.

#### D23 — Execution mode (superseded)

Explicitly select a dedicated non-web bootstrap profile. The process must
exit automatically when complete and use distinct exit codes for outcomes.

## M02 — User & Role Management

- Each account has exactly one role: EMPLOYEE or ADMIN.
- Admin inherits employee permissions and booking rules.
- No quota bypass for Admin.
- Account profile contains first name, last name, and email.
- Users can edit their own first and last names.
- Admin manages employee profiles and account status.
- Admin can create Admin accounts or promote employees.
- Normal UI cannot demote, suspend, or deactivate Admin.
- Admin privilege removal requires a controlled process.
- No permanent account deletion through the application.
- Preserve account and booking history.

Account statuses:
- PENDING_ACTIVATION
- ACTIVE
- SUSPENDED
- INACTIVE

Allowed lifecycle transitions:
- PENDING_ACTIVATION -> ACTIVE
- ACTIVE -> SUSPENDED
- SUSPENDED -> ACTIVE
- ACTIVE -> INACTIVE
- SUSPENDED -> INACTIVE
- INACTIVE -> ACTIVE

Reactivation preserves account identity and history.

## M03 — Building Management

- Hierarchy: Building -> Floor -> Meeting Room.
- Admin can create, edit, enable, and disable buildings
  and floors.
- Preserve historical records.
- Disabling a building or floor requires resolving
  affected current and future effective bookings.
- Disabled ancestors prevent new descendant bookings.

## M04 — Meeting Room Management

- Rooms belong to floors.
- Rooms contain code, name, capacity, description,
  image, and equipment.
- Equipment is managed through a master list.
- Equipment quantities are configured per room.
- Room status: ACTIVE or INACTIVE.
- Temporary maintenance is separate from room status.
- Maintenance requires start time, end time, and reason.
- Resolve affected bookings before applying maintenance.

Operating hours:
- Global operating hours by day of week.
- Room-specific hours override global hours.
- Missing room override falls back to global hours.
- Explicit room closure overrides global hours.
- Resolve affected bookings before changing hours.

## M05 — Room Availability

- Daily availability timetable.
- Rooms displayed as rows and time slots as columns.
- Mobile-friendly card layout.
- Time slot interval: 30 minutes.
- Filter by room, building, floor, date, time,
  capacity, and equipment.
- Show availability, booker name, and booking time.
- Do not expose private meeting details in public
  availability views.

## M06 — Room Booking

- Booking confirmation is automatic.
- One booking contains one room and one continuous period.
- Minimum booking duration: 30 minutes.
- Maximum booking duration: 120 minutes.
- Booking times align to 30-minute slots.
- Booking must remain within one local calendar day.
- Booking window: today through today + 30 days inclusive.
- Same-day booking is allowed before the selected start.
- Meeting title is required.
- Participant count is required and must be positive.
- Participant count must not exceed room capacity.
- Meeting description is optional.
- Review booking details before final confirmation.
- Prevent overlapping bookings for the same room.
- Prevent overlapping bookings for the same user.
- Adjacent bookings are allowed.
- Use half-open time intervals [start, end).
- Revalidate booking rules during final confirmation.

## M07 — Booking Quota Management

- Default daily quota: 120 minutes per account.
- Same quota applies to EMPLOYEE and ADMIN.
- Quota is calculated using the booking date.
- Confirmed bookings consume quota.
- Cancellation before start restores the full quota.
- No quota restoration after booking start.
- Unused quota does not roll over.
- Admin can configure future-effective quota policies.
- Existing confirmed bookings are grandfathered.
- New and modified bookings use the applicable policy.
- Maximum duration per booking remains 120 minutes
  regardless of daily quota policy changes.

## M08 — Booking Management

Booking statuses:
- CONFIRMED
- CANCELLED
- COMPLETED

- Employees can view their bookings and history.
- Employees can modify bookings before start time.
- Employees can cancel bookings before start time.
- Modifications require full rule revalidation.
- Admin can view all bookings.
- Admin can modify or cancel future bookings with reason.
- Admin operations follow normal booking restrictions.
- Preserve booking history.
- Account suspension preserves existing bookings.
- Account deactivation cancels not-yet-started bookings.
- Automatic cancellations require audit records.

## Cross-Cutting Rules

- Business timezone: Asia/Bangkok.
- Enforce permissions and business rules on the backend.
- Record important actions across M01-M08 in audit logs.
- Never expose sensitive credentials or token values.
- Preserve historical records.
- Prevent race conditions and concurrent booking conflicts.

## Pending Clarifications

- Company email domains and production approval.
- Invitation and password reset email delivery configuration.
- Stronger password blocklist coverage and production dataset approval.
- Account activation cancellation rules.
- Admin email change and verification workflow.
- Global and IP-based rate limits.
- Audit retention period and privacy policy.
- Default behavior when no operating hours exist.
- Reservation behavior before final booking confirmation.

Do not implement unresolved behavior without approval.
