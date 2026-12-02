![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Session Management

| | |
|---|---|
| **Route** | `/sessionsView` |
| **Dashboard class** | `ui/administration/view/DashboardSessionsView.java` |
| **How a user gets here** | The side menu: Administration, then Session Management (`sessionManagementViewMenuItem`). The item is shown to users who hold any scheduler policy or `ALL`. |

The view lists the sessions of the users logged in to the dashboard: the session id, username, size, number of UI instances, creation time and last access. The session id is a button that opens the session's details. A session can be ended from its row, and `End All Sessions` ends the sessions of every other user.

## Tests

4 test methods, 2 scenarios.

### `admin/SessionsIT`

The details of another session, and ending it. Each test makes a second, separate login in a browser context of its own and works on that session only, because every other test shares the admin's session.

#### `endAnotherUserSession`

A second browser logs in and its session id (the `JSESSIONID` cookie) is noted. The admin opens the view, filters the grid by that session id, clicks `End Session` in its row and confirms. The notification `The users session has been successfully ended!` must be shown, and the second browser, once reloaded, must show the login form. The dashboard may already be reloading that browser itself, because it is told through server push that its session has ended; the test then lets that reload stand instead of starting its own.

- **Tags:** `admin`, `sessions`, `mutating`
- **Expectations:** `expectations/admin/sessions.yaml`, scenario `end another user session`

#### `showAnotherUserSessionDetails`

A second browser logs in. The admin filters the grid by its session id and clicks the session id button. The session details dialog must open, and its fields must include the session id and the locale `English`.

- **Tags:** `admin`, `sessions`, `mutating`
- **Expectations:** `expectations/admin/sessions.yaml`, scenario `end another user session` (the same scenario holds the details label and the locale)

### `admin/AdminGridsIT`

The columns and rows of the administration views that are a list. One data-driven method covers all of them. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `grid` (data-driven)

Opens the scenario's route and waits for its grid to load. It then checks what the scenario gives: the number of rows, the column headers in their order, and the rows. Each expected row must match a row of the grid in every column, and with `rowsExact` the grid must hold no other rows.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/grids.yaml`
- **Scenarios:**
  - `sessions view lists the harness session` (`sessions`): the columns Session Identifier, Username, Session Size (bytes), Number of UI Instances, Session Creation Time and Session Last Accessed, and a row for a session of `admin`. Other rows are allowed.

### `admin/AdminNavigationIT`

Every item of the Administration menu opens its view. One data-driven method covers all the items. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `menuItemOpensView` (data-driven)

Opens the dashboard, expands the Administration menu and clicks the scenario's menu item. The browser must be on the scenario's route, and the heading text of the view must be shown.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/navigation.yaml`
- **Scenarios:**
  - `Session Management` (`smoke`): menu item `sessionManagementViewMenuItem`, route `sessionsView`, heading `Session Management`

## Also exercised by

- [`access`](../access/README.md): `AccessViewsIT` checks which personas are offered this view and may open it.

## Not covered

- `End All Sessions`.
- The `Refresh` button.
