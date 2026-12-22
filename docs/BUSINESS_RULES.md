# BookedMR — Business Rules

## Baseline

Based on project requirement decisions Q001-Q060
and final decisions D01-D08.

Confirmed for project development.
Company production approval is pending.

If a rule is ambiguous or missing, request clarification.
Do not invent or silently change business rules.

## M01 — Authentication

### Account Activation
- Login uses company email and password.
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
- Locked accounts cannot log in.
- Login lock is separate from account lifecycle status.

### Sessions
- JWT access token lifetime: 15 minutes.
- Maximum session lifetime: 8 hours from login.
- No sliding session expiration.
- Access tokens must not outlive their sessions.
- Refresh token rotation is required.
- Multiple concurrent device sessions are allowed.
- Logout revokes only the current session.
- Password change and reset revoke all sessions.
- Suspension and deactivation revoke all sessions.
- Reactivated accounts must log in again.

### Admin Bootstrap
- First Admin creation requires a controlled process.
- Emergency recovery requires a controlled process.
- No public emergency unlock endpoint.
- No hardcoded credentials in SQL or source control.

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

- Company email domain and production approval.
- Invitation and password reset email delivery configuration.
- Stronger password blocklist coverage and production dataset approval.
- Password reset eligibility for locked accounts.
- Effect of login lock on existing sessions.
- Account activation cancellation rules.
- Admin email change and verification workflow.
- Global and IP-based rate limits.
- Audit retention period and privacy policy.
- Default behavior when no operating hours exist.
- Reservation behavior before final booking confirmation.
- Email delivery failure and retry behavior.

Do not implement unresolved behavior without approval.
