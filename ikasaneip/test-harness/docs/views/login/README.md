![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Login

| | |
|---|---|
| **Route** | `/login` |
| **Dashboard class** | `ui/security/view/LoginView.java` |
| **How a user gets here** | Opening the dashboard without a session, logging out, or being sent here from any link while logged out. |

The login page takes a username and password, and offers a language for the dashboard. A user who was on their way to a link is taken to it after logging in.

## Tests

4 test methods, 5 scenarios.

### `auth/LoginIT`

Login, logout and links opened before logging in. These tests start **without** a session (`@Unauthenticated`); every other test in the harness starts already logged in.

#### `login` (data-driven)

Opens the login page, types the scenario's username and password and submits. A scenario that expects success must leave the login page and, when it names a landing route, arrive on it. A scenario that expects failure must stay on the login page with its error shown.

- **Tags:** `auth`, `portable`
- **Expectations:** `expectations/auth/login.yaml`. `configured` in a scenario means the dashboard username and password of the harness configuration.
- **Scenarios:**
  - `valid credentials land on the dashboard` (`smoke`)
  - `wrong password is rejected`
  - `unknown user is rejected`

#### `logoutReturnsToTheLoginPage`

Logs in, then logs out from the application layout. The login form must be shown again.

- **Tags:** `auth`, `portable`

#### `deepLinkIsRestoredAfterLogin` (data-driven)

Navigates to the scenario's route without a session, and must be sent to the login page. It then logs in, and must land on the route it first asked for, not on the dashboard.

- **Tags:** `auth`, `portable`
- **Expectations:** `expectations/auth/deep-links.yaml`
- **Scenarios:**
  - `a parameterised route` (`smoke`): `eventLifeId/EVT-A-001`
  - `a plain route` (`smoke`): `Search`

### `auth/LocaleIT`

The language chosen on the login page.

#### `chosenLanguageIsUsedAfterLoginAndRemembered`

Chooses 日本語 in the login page's language selector. The choice must be stored in the `ikasan-language` cookie as `ja`, and a second login page opened in the same browser must already offer 日本語. After logging in, the side menu must be in Japanese (the Search and Scheduler items are checked).

- **Tags:** `auth`, `smoke`

## Also exercised by

- Every other test relies on a login made once per run (and once per persona): see [How a run works](../../../README.md#how-a-run-works).
- [`access`](../access/README.md): each persona logs in through this page before its access is checked.
- [`sessionsView`](../sessionsView/README.md): `SessionsIT` makes a second, separate login, and checks that browser is back on the login page once its session is ended.

## Not covered

- Languages other than Japanese.
- Login through an LDAP directory (the harness runs no LDAP server).
- A disabled or locked user.
