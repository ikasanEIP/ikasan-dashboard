![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Roles

| | |
|---|---|
| **Route** | `/roleManagement` |
| **Dashboard class** | `ui/administration/view/RoleManagementView.java` |
| **How a user gets here** | The side menu: Administration, then Roles (`roleManagementMenuItem`). The item is shown to users who hold a role administration policy or `ALL`. |

The view lists the roles, with filters on name and description. A user who may change roles can add a role with the plus button and delete one with its trash icon. Double-clicking a role opens its profile, with a panel each for the users, groups, policies, integration modules and job plans associated with the role.

## Tests

6 test methods, 2 scenarios.

### `admin/RolesIT`

Creating and deleting roles, duplicate role names, and the policies and users of a role. Each test creates its own uniquely named role and deletes it afterwards, so the baseline roles are never changed.

#### `createAndDeleteARole`

Clicks the plus button, fills in the name and description of the `Create a New Role` dialog and saves. The dialog must close, and the role must be listed when the grid is filtered by its name. The test then clicks the role's trash icon, and the role must disappear from the grid.

- **Tags:** `admin`, `roles`, `mutating`
- **Expectations:** `expectations/admin/roles.yaml`, scenario `create role`

#### `duplicateRoleNameIsRejected`

Creates a role, then tries to create a second role with the same name and another description. The notification `Role names must be unique` must be shown, and the view, opened again, must still show the role with its first description. This is a regression test: a second save used to overwrite the first role.

- **Tags:** `admin`, `roles`, `mutating`
- **Expectations:** `expectations/admin/roles.yaml`, scenario `duplicate role name is rejected`

#### `addAPolicyToARole`

Creates a role and double-clicks it to open its profile (`Role Profile - <name>`). It expands `Associated Policies`, clicks the add policy button, filters the `Select Policy` dialog to `wiretap-read` and double-clicks that policy: the policy must appear among the role's policies. Clicking the policy's trash icon must remove it again.

- **Tags:** `admin`, `roles`, `mutating`
- **Expectations:** `expectations/admin/roles.yaml`, scenarios `create role` and `add a policy to a role`

#### `addAUserToARole`

Creates a role and opens its profile. It expands `Associated Users`, clicks `Add User`, filters the `Select User` dialog to `admin` and double-clicks the row whose username is exactly `admin`: the user must appear among the role's users. Clicking the user's trash icon must remove it again.

- **Tags:** `admin`, `roles`, `mutating`
- **Expectations:** `expectations/admin/roles.yaml`, scenarios `create role` and `add a user to a role`

### `admin/AdminGridsIT`

The columns and rows of the administration views that are a list. One data-driven method covers all of them. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `grid` (data-driven)

Opens the scenario's route and waits for its grid to load. It then checks what the scenario gives: the number of rows, the column headers in their order, and the rows. Each expected row must match a row of the grid in every column, and with `rowsExact` the grid must hold no other rows.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/grids.yaml`
- **Scenarios:**
  - `roles view lists the baseline roles` (`smoke`, `roles`): exactly the five roles the dashboard creates on start-up, `ADMIN`, `User`, `RESTAccess`, `AdminUser` and `WriteUser`, each with its description. Classes that add roles are tagged `mutating` and run after this one.

### `admin/AdminNavigationIT`

Every item of the Administration menu opens its view. One data-driven method covers all the items. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `menuItemOpensView` (data-driven)

Opens the dashboard, expands the Administration menu and clicks the scenario's menu item. The browser must be on the scenario's route, and the heading text of the view must be shown.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/navigation.yaml`
- **Scenarios:**
  - `Roles` (`smoke`): menu item `roleManagementMenuItem`, route `roleManagement`, heading `Role Management`

## Also exercised by

- [`access`](../access/README.md): `AccessAdminIT` opens this view as a persona that may only read roles, and checks that neither the plus button nor a trash icon is offered. `AccessViewsIT` checks which personas are offered this view and may open it.

## Not covered

- Adding integration modules to a role in its profile (`Associated Integration Modules`): no test does this in the dashboard. Assigning a module to roles over REST is covered by `RestRoundTripIT`, method `moduleIsAssignedToRoles`: see [`rest-api`](../rest-api/README.md).
- The `Associated Groups` and `Associated Job Plans` panels of a role's profile.
