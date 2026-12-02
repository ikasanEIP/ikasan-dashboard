![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Users

| | |
|---|---|
| **Route** | `/userManagement` |
| **Dashboard class** | `ui/administration/view/UserManagementView.java` |
| **How a user gets here** | The side menu: Administration, then Users (`userManagementMenuItem`). The item is shown to users who hold a user administration policy or `ALL`. |

The view lists the dashboard's users, with a filter on each column. A user who may change users can add one with the plus button. Double-clicking a user opens its profile, where roles are added and removed, and where the user's LDAP groups, security changes and dashboard activity are listed.

## Tests

7 test methods, 2 scenarios.

### `admin/UsersIT`

Creating users, the validation of the new user form, the default role, and adding and removing a role. Users cannot be deleted in the dashboard, so each run creates users whose names end in a suffix unique to the run. The next baseline removes them.

#### `createUser`

Opens the `New User` dialog with the plus button, fills in the username, first name, surname, email and password, and saves. The dialog must close, and the user must be listed when the grid is filtered by the username. The test then opens the user's profile and its `Ikasan Roles` panel: the role `User`, which every new user is given, must be listed.

- **Tags:** `admin`, `users`, `mutating`
- **Expectations:** `expectations/admin/users.yaml`, scenario `create user`

#### `newUserFieldsAreValidated`

Opens the `New User` dialog and saves it empty. A message must be shown for each of the five required fields: username, first name, surname, email address and password. `Cancel` must close the dialog.

- **Tags:** `admin`, `users`, `mutating`
- **Expectations:** `expectations/admin/users.yaml`, scenario `new user validation`

#### `addAndRemoveARole`

Creates a user, then opens its profile and its `Ikasan Roles` panel. It clicks `Add Role`, filters the `Select role` dialog to `WriteUser` and double-clicks that role: the role must appear among the user's roles. Clicking the role's trash icon must remove it again.

- **Tags:** `admin`, `users`, `mutating`
- **Expectations:** `expectations/admin/users.yaml`, scenarios `create user` and `add and remove a role`

#### `filterUsersByFullUsername`

Creates a user whose name holds a dot and hyphens (`harness.filter-user-<suffix>`), opens the view again and types the full username into the username filter. The user must be listed. This is a regression test for Solr, where a username that holds a separator used never to match its full name.

- **Tags:** `admin`, `users`, `mutating`
- **Expectations:** `expectations/admin/users.yaml`, scenarios `create user` and `filter users by full username`

#### `duplicateUsernameIsRejected`

Creates a user with the first name `Original`, then tries to create a second user with the same username and the first name `Duplicate`. The notification `Usernames must be unique` must be shown. Opened again and filtered by the username, the grid must still show the first name `Original` and not `Duplicate`.

- **Tags:** `admin`, `users`, `mutating`
- **Expectations:** `expectations/admin/users.yaml`, scenarios `create user` and `duplicate username is rejected`

### `admin/AdminGridsIT`

The columns and rows of the administration views that are a list. One data-driven method covers all of them. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `grid` (data-driven)

Opens the scenario's route and waits for its grid to load. It then checks what the scenario gives: the number of rows, the column headers in their order, and the rows. Each expected row must match a row of the grid in every column, and with `rowsExact` the grid must hold no other rows.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/grids.yaml`
- **Scenarios:**
  - `users view lists the admin user` (`smoke`, `users`): the columns Username, First Name, Surname, Email Address, Department and Last Access, and exactly one row, the user `admin` that the dashboard creates on start-up. Classes that add users are tagged `mutating` and run after this one.

### `admin/AdminNavigationIT`

Every item of the Administration menu opens its view. One data-driven method covers all the items. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `menuItemOpensView` (data-driven)

Opens the dashboard, expands the Administration menu and clicks the scenario's menu item. The browser must be on the scenario's route, and the heading text of the view must be shown.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/navigation.yaml`
- **Scenarios:**
  - `Users` (`smoke`): menu item `userManagementMenuItem`, route `userManagement`, heading `User Management`

## Also exercised by

- [`access`](../access/README.md): `AccessAdminIT` opens this view as a persona that may only read users, and checks that the plus button is not offered. `AccessViewsIT` checks which personas are offered this view and may open it.

## Not covered

- Users cannot be edited or deleted in the dashboard, so there are no such tests.
- The `LDAP Groups`, `User Security Changes` and `Dashboard Activity` panels of a user's profile.
- The column filters other than the username filter.
