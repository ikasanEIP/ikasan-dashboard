![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Groups

| | |
|---|---|
| **Route** | `/groupManagement` |
| **Dashboard class** | `ui/administration/view/GroupManagementView.java` |
| **How a user gets here** | The side menu: Administration, then Groups (`groupManagementMenuItem`). The item is shown to users who hold a group administration policy or `ALL`. |

The view lists the groups of type `application`, with filters on name and description. Such groups only arrive through an LDAP synchronisation. Double-clicking a group opens its profile, which lists the roles and the users associated with the group.

## Tests

2 test methods, 2 scenarios.

No test class is written for this view alone. It is covered by one scenario of each of the two data-driven classes below.

### `admin/AdminGridsIT`

The columns and rows of the administration views that are a list. One data-driven method covers all of them. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `grid` (data-driven)

Opens the scenario's route and waits for its grid to load. It then checks what the scenario gives: the number of rows, the column headers in their order, and the rows. Each expected row must match a row of the grid in every column, and with `rowsExact` the grid must hold no other rows.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/grids.yaml`
- **Scenarios:**
  - `groups view is empty without LDAP` (`groups`): the columns Group Name, Group Type and Description, and no rows

### `admin/AdminNavigationIT`

Every item of the Administration menu opens its view. One data-driven method covers all the items. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `menuItemOpensView` (data-driven)

Opens the dashboard, expands the Administration menu and clicks the scenario's menu item. The browser must be on the scenario's route, and the heading text of the view must be shown.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/navigation.yaml`
- **Scenarios:**
  - `Groups` (`smoke`): menu item `groupManagementMenuItem`, route `groupManagement`, heading `Group Management`

## Also exercised by

- [`access`](../access/README.md): `AccessViewsIT` checks which personas are offered this view and may open it.

## Not covered

- LDAP groups (they need an LDAP server). The list is empty in every run, so no group's profile is opened, and the role a profile can give to a group is never added.
- Groups cannot be edited or deleted in the dashboard, so there are no such tests.
