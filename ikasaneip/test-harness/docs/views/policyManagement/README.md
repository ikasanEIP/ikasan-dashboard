![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Policies

| | |
|---|---|
| **Route** | `/policyManagement` |
| **Dashboard class** | `ui/administration/view/PolicyManagementView.java` |
| **How a user gets here** | The side menu: Administration, then Policies (`policyManagementMenuItem`). The item is shown to users who hold a policy administration policy or `ALL`. |

The view lists the policies, with filters on name and description. Double-clicking a policy opens its profile, which shows the policy's name and description and has a grid for the roles that hold it. That grid is never filled: the code that fills it is commented out in `PolicyManagementDialog`. The view is read only: it has no control to add, change or delete a policy.

## Tests

4 test methods, 2 scenarios.

### `admin/PoliciesIT`

Filtering the list of policies and opening a policy's profile.

#### `filterPoliciesByName`

Opens the view and types `wiretap` into the name filter. The grid must hold exactly the six policies whose names contain it, each with its description.

- **Tags:** `admin`, `policies`
- **Expectations:** `expectations/admin/policies.yaml`, scenario `filter policies by name`

#### `openAPolicyProfile`

Filters the grid to `wiretap-read` and double-clicks that policy. The dialog `Policy Profile - wiretap-read` must open, with its read-only fields found by their labels: Name must hold `wiretap-read` and Description the policy's description. Closing the dialog must hide it.

- **Tags:** `admin`, `policies`
- **Expectations:** `expectations/admin/policies.yaml`, scenario `open a policy profile`

### `admin/AdminGridsIT`

The columns and rows of the administration views that are a list. One data-driven method covers all of them. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `grid` (data-driven)

Opens the scenario's route and waits for its grid to load. It then checks what the scenario gives: the number of rows, the column headers in their order, and the rows. Each expected row must match a row of the grid in every column, and with `rowsExact` the grid must hold no other rows.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/grids.yaml`
- **Scenarios:**
  - `policies view lists the baseline policies` (`policies`): 104 rows, the columns Policy Name and Description, and exactly the policies the dashboard creates on start-up, each with its description

### `admin/AdminNavigationIT`

Every item of the Administration menu opens its view. One data-driven method covers all the items. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `menuItemOpensView` (data-driven)

Opens the dashboard, expands the Administration menu and clicks the scenario's menu item. The browser must be on the scenario's route, and the heading text of the view must be shown.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/navigation.yaml`
- **Scenarios:**
  - `Policies` (`smoke`): menu item `policyManagementMenuItem`, route `policyManagement`, heading `Policy Management`

## Also exercised by

- [`access`](../access/README.md): `AccessViewsIT` checks which personas are offered this view and may open it.

## Not covered

- Policies cannot be edited or deleted in the dashboard, so there are no such tests.
- The grid of roles in a policy's profile: the dashboard never fills it (see above), so there is nothing to check.
- The description filter.
