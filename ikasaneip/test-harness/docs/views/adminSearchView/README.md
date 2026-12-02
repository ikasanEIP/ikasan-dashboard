![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Audit

| | |
|---|---|
| **Route** | `/adminSearchView` |
| **Dashboard class** | `ui/administration/view/AdministrationSearchView.java` (its content is `SystemEventSearchView.java`, in the same package) |
| **How a user gets here** | The side menu: Administration, then Audit (`systemEventMenuItem`). The item is shown to users who hold a system event policy or `ALL`. |

The audit view searches the system events the dashboard records and the ones modules send to it, such as dashboard logins. A search covers a date range and an optional search term. The results can be filtered by actor, context and event text, opened to see an event's details, and exported to a CSV file.

## Tests

4 test methods, 1 scenario.

### `admin/AuditIT`

The system event search, the actor filter, the event details dialog and the CSV export. Each test opens the view and runs the default search (today, from midnight to midnight). The run's own login is a system event, so there is always something to find; the search is repeated until it returns records, because an event is indexed a moment after it is written.

#### `searchAndFilterTodaysSystemEvents`

Runs the default search. The results label must report at least one record. It then types `admin` into the actor filter, and the grid must hold the row of the admin user's dashboard login; other rows are allowed.

- **Tags:** `admin`, `audit`, `smoke`
- **Expectations:** `expectations/admin/audit.yaml`, scenario `search today's system events`

#### `openSystemEventDetails`

Runs the default search and double-clicks a row that contains `admin`. The `System Event Details` dialog must open. It is then closed.

- **Tags:** `admin`, `audit`
- **Expectations:** `expectations/admin/audit.yaml`, scenario `system event details`

#### `exportSystemEventsToCsv`

Runs the default search and clicks the export button (`export to csv file`). A file must be downloaded whose name matches `system-events-results-.*\.csv`.

- **Tags:** `admin`, `audit`
- **Expectations:** `expectations/admin/audit.yaml`, scenario `export system events to csv`

### `admin/AdminNavigationIT`

Every item of the Administration menu opens its view. One data-driven method covers all the items. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `menuItemOpensView` (data-driven)

Opens the dashboard, expands the Administration menu and clicks the scenario's menu item. The browser must be on the scenario's route, and the heading text of the view must be shown.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/navigation.yaml`
- **Scenarios:**
  - `Audit` (`smoke`): menu item `systemEventMenuItem`, route `adminSearchView`, heading `System Events`

## Also exercised by

- [`ingestion`](../ingestion/README.md): `IngestionIT` sends system events over REST and finds them here with the actor filter.
- [`access`](../access/README.md): `AccessViewsIT` checks which personas are offered this view and may open it.

## Not covered

- A search over a date range other than today, or with a search term.
- The context filter and the event text filter of the results.
