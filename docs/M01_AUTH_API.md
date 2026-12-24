# M01 authentication API

The Angular app and API share an HTTPS origin. Use a same-origin proxy
during development. No cross-origin access is configured. All paths below
are relative to `/api/auth`. POST bodies use JSON and property names are
case-sensitive. IDs are integers. Timestamps are ISO 8601 UTC strings.

## Browser flow

1. GET `/csrf` before the first POST and after reloading. Store the returned
   masked `token` in memory. Send it as `X-XSRF-TOKEN` on **every** POST,
   including login, refresh and authenticated calls. The browser also sends
   the HttpOnly CSRF cookie. Angular's default cookie reader cannot read it.
   Use an interceptor limited to the API origin to attach the header.
2. POST `/login` with credentials, or POST `/refresh` to resume a session.
   Do not attach an old Authorization header to public endpoints. The browser
   handles cookies. Use credentials on requests and never expose the refresh
   value to application code.
3. Store `accessToken` in memory only. Send `Authorization: Bearer <accessToken>`
   on protected requests. Use the returned role for navigation. The server
   checks current role, user status, login lock, session ownership, expiry
   and revocation on authenticated requests.
4. Refresh before `expiresAt`. Coordinate a single in-flight refresh across
   requests and tabs sharing a cookie. Never retry the same refresh token.
   Reuse revokes that session. If refresh fails, discard local auth state
   and require login. Avoid automatic replay of state-changing requests.
5. On reload, a shared generation marker permits one coordinated refresh
   before initial navigation. The marker alone never grants access. A rejected
   or failed rotation requires login. Never persist tokens in web storage,
   application logs, error reports or analytics.
6. POST `/logout` with a valid access token. Logout revokes only that session.
   A successful password change revokes all sessions for the authenticated user.
   Keep each POST and browser invalidation under one exclusive Web Lock.
   Complete any needed rotation before acquiring that lock. A change-password
   401 with `INVALID_CREDENTIALS` indicates an incorrect current password.
   A protected 401 with `UNAUTHORIZED` means the session can no longer be used.

## Endpoints

| Method and path | Authorization | JSON fields | Success |
|---|---|---|---|
| GET `/csrf` | Public | None | 200 with `token` |
| POST `/admin/invitations` | Admin | `username`, `email`, `firstName`, `lastName`, `role` | 201 with `userId` |
| POST `/admin/invitations/{id}/resend` | Admin | None | 204 |
| POST `/activate` | Public | `token`, `password` | 204 |
| POST `/login` | Public | `username`, `password` | 200 with access response |
| POST `/refresh` | Refresh cookie | None | 200 with access response |
| POST `/logout` | Bearer | None | 204 |
| POST `/forgot-password` | Public | `email` | 202 |
| POST `/reset-password` | Public | `token`, `password` | 204 |
| POST `/change-password` | Bearer | `currentPassword`, `password` | 204 |
| POST `/admin/users/{id}/unlock` | Admin | None | 204 |

All request fields are strings. Use `EMPLOYEE` or `ADMIN` for role.
Usernames must contain 3–30 ASCII letters, digits, periods, underscores or
hyphens. Whitespace is rejected. The server lowercases usernames with
`Locale.ROOT` and enforces case-insensitive uniqueness. Login never falls
back to email. Recovery still uses email and activation uses a token.
Names must contain 1–100 Unicode code points after stripping surrounding
whitespace. Creation requires a valid, unique email of at most 254 characters
on an exact allowlisted domain. Email comparison is case-insensitive.
Passwords retain spaces, case and Unicode exactly. New passwords require
15–128 code points and a successful local blocklist check.

Both access responses contain `accessToken`, `expiresAt`, `sessionExpiresAt`,
`userId` and `role`. Access lasts at most 15 minutes, capped at eight hours
from login. Refresh rotates the cookie without extending that deadline.
Each login creates a separate session. Public health remains GET `/api/health`.

| Cookie | Scope | Lifetime |
|---|---|---|
| `__Host-XSRF-TOKEN` | Secure, HttpOnly, SameSite=Strict, path /, no Domain | Browser session |
| `__Host-bookedmr-refresh` | Secure, HttpOnly, SameSite=Strict, path /, no Domain | Remaining session lifetime, cleared by successful logout or authenticated password change |

POST `/reset-password` revokes all sessions belonging to the reset token owner.
It does not clear the browser refresh cookie. The browser may be signed in
as a different user. Neither reset success nor failure identifies the owner
to the client. After success, before leaving the reset page, revalidate a
still-current browser session via `/refresh`. Keep an unrelated valid session.
A revoked cookie cannot resume the reset account.

Activation and reset tokens are single-use. Opening a page must not submit
the token. Submit it only with the new password. Activation expires in 24
hours and reset in 30 minutes. Resends and reset requests each have a
60-second cooldown and their own five-per-account rolling 24-hour limit.
The initial invitation starts the cooldown but does not count as a resend.
Forgot-password returns the same 202 for unknown, ineligible, throttled
and accepted requests when delivery is configured. Display a generic message.

## Errors

Auth errors contain an `error` string. A 401 includes a Bearer challenge.
Handle HTTP status first. Infrastructure and routing errors may have a
different response shape.

| HTTP | Codes | Client action |
|---|---|---|
| 400 | `INVALID_INPUT`, `INVALID_TOKEN`, `PASSWORD_REJECTED` | Correct input or request a new link |
| 401 | `INVALID_CREDENTIALS`, `UNAUTHORIZED` | Check credentials or authenticate again |
| 403 | `FORBIDDEN` | Check CSRF and permissions. Do not retry blindly |
| 409 | `CONFLICT` | Check duplicate username or email, account state or unlock eligibility |
| 429 | `RATE_LIMITED` | Wait before asking the Admin to resend |
| 503 | `UNAVAILABLE` | Contact the operator about missing configuration |
| 500 | `INTERNAL_ERROR` | Report the failure without request bodies or credentials |

## Operator configuration

- Supply `BOOKEDMR_SECURITY_JWT_KEY` as standard Base64 for at least 32
  cryptographically random bytes in a protected secret store. The backend
  uses HS256, issuer `bookedmr` and audience `bookedmr-api`. Use one key
  per environment. Missing keys prevent login and refresh. Invalid key
  configuration can prevent startup.
- Set `BOOKEDMR_SECURITY_EMAIL_ALLOWED_DOMAINS` to comma-separated domains
  and `BOOKEDMR_SECURITY_PASSWORD_BLOCKLIST` to the local UTF-8 file.
- Provide one approved `AuthMail` bean to enable invitation, resend and
  recovery requests. Only tests supply a mock. The app returns 503 for
  those operations without a provider. Successful issuance commits before
  delivery. A provider failure gets a separate audit entry. A manual
  retry follows the same cooldown and quota. No real mail is configured.
- Five consecutive login failures lock the account and revoke all sessions.
  An ACTIVE locked account can reset its password. Only Admin unlock clears
  the lock. Password changes and resets revoke all sessions and outstanding
  refresh credentials. A password change also invalidates outstanding reset links.
