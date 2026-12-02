![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# No access

| | |
|---|---|
| **Route** | `/noaccess` |
| **Dashboard class** | `ui/general/component/NoAccessView.java` |
| **How a user gets here** | A logged in user is sent here in place of a landing page when their roles hold neither a dashboard policy nor a scheduler policy (`ui/util/DashboardContextNavigator.java`). |

The view tells the user that they are logged in but that their roles give them no part of the dashboard, advises them to ask an administrator, and offers a button to log out. It is shown without the side menu.

## Tests

1 test method.

### `access/AccessViewsIT`

This class checks which views each persona may open. Its data-driven test is described in [`access`](../access/README.md); the one test about a user with no landing page is described here.

#### `aUserWithoutAnyLandingPageIsToldAndMayLogOut`

Opens the dashboard's root route as `access-nothing`, a persona that holds only `system_event-read`. The message of this view must be shown and must contain `You are logged in as [access-nothing]`. The test then clicks the log out button, and the login form must be shown.

- **Tags:** `access`, `mutating`
- **Persona:** `access-nothing`

## Also exercised by

Nothing else.

## Not covered

Nothing known.
