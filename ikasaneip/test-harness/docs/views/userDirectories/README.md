![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# LDAP Configuration

| | |
|---|---|
| **Route** | `/userDirectories` |
| **Dashboard class** | `ui/administration/view/UserDirectoriesView.java` |
| **How a user gets here** | The side menu: Administration, then LDAP Configuration (`userDirectoryManagementMenuItem`). The item is shown to users who hold a user directory policy or `ALL`. |

The view lists the LDAP directories configured for the dashboard, in their order. A directory can be added, edited, disabled and enabled, deleted, moved up or down the order, tested and synchronised.

## Tests

3 test methods, 1 scenario.

### `admin/UserDirectoriesIT`

Adding, disabling, enabling and deleting a directory, and the validation of the directory form. None of these steps contacts the LDAP server.

#### `directoryLifecycle`

Clicks `Add Directory` and fills in the `Configure LDAP` dialog: a directory name with a suffix unique to the run, the server URL, username, password, user DN and group DN. It clicks `Populate default attributes` and saves: the notification `Saved` must be shown and the directory must be listed. `Disable` in its row must give the notification `Disabled`, and `Enable` the notification `Enabled`. Finally `Delete` must give `Deleted!`, and the directory must leave the grid; the delete is made even when an earlier step fails.

- **Tags:** `admin`, `ldap`, `mutating`
- **Expectations:** `expectations/admin/directories.yaml`, scenario `directory lifecycle`

#### `directoryFormIsValidated`

Opens the `Configure LDAP` dialog and saves it empty. The notification `Please check forms for errors.` must be shown and the dialog must stay open. `Cancel` must close it.

- **Tags:** `admin`, `ldap`, `mutating`
- **Expectations:** `expectations/admin/directories.yaml`, scenario `directory validation`

### `admin/AdminNavigationIT`

Every item of the Administration menu opens its view. One data-driven method covers all the items. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `menuItemOpensView` (data-driven)

Opens the dashboard, expands the Administration menu and clicks the scenario's menu item. The browser must be on the scenario's route, and the heading text of the view must be shown.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/navigation.yaml`
- **Scenarios:**
  - `LDAP Configuration` (`smoke`): menu item `userDirectoryManagementMenuItem`, route `userDirectories`, heading `LDAP Configuration`

## Also exercised by

- [`access`](../access/README.md): `AccessViewsIT` checks that no persona is offered this view or may open it.

## Not covered

- `Test` and `Synchronise` (they need an LDAP server).
- `Edit`, and moving a directory up or down the order.
