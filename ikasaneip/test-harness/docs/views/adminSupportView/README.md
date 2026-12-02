![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Support

| | |
|---|---|
| **Route** | `/adminSupportView` |
| **Dashboard class** | `ui/administration/view/AdministrationSupportView.java` |
| **How a user gets here** | The side menu: Administration, then Support (`supportMenuItem`). The item is shown to users who hold a system event policy or `ALL`. |

The support view offers four downloads, each in its own widget with a `Download` button: the dashboard's logs, the Solr logs, the logs of a chosen module or agent, and the system events of the last 24 hours. Each download is a ZIP file.

## Tests

2 test methods, 5 scenarios.

### `admin/SupportIT`

The `Download` button of each widget. A widget either delivers a file or says why it cannot. Which of the two happens depends on where the dashboard runs, so each scenario states it, and an environment can override it in `expectations/env/<env>/admin/support.yaml`.

#### `download` (data-driven)

Opens the view and clicks `Download` in the widget with the scenario's heading. A scenario that expects a download must receive a file whose name matches its pattern. Otherwise the scenario's notification must be shown, or its validation message must appear on the widget's field.

- **Tags:** `admin`, `support`
- **Expectations:** `expectations/admin/support.yaml`
- **Scenarios:**
  - `system events of the last 24 hours` (`smoke`): a file named `system-events-<time>.zip`
  - `dashboard logs`: a file named `dashboard-logs-<time>.zip`
  - `solr logs`: the notification `Cannot download`, because no Solr installation runs next to the dashboard
  - `module logs require a module selection`: with no module chosen, the field shows `A module/agent name must be selected!`

### `admin/AdminNavigationIT`

Every item of the Administration menu opens its view. One data-driven method covers all the items. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `menuItemOpensView` (data-driven)

Opens the dashboard, expands the Administration menu and clicks the scenario's menu item. The browser must be on the scenario's route, and the heading text of the view must be shown.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/navigation.yaml`
- **Scenarios:**
  - `Support` (`smoke`): menu item `supportMenuItem`, route `adminSupportView`, heading `Download the System Events Generated in the Last 24 Hours`

## Also exercised by

- [`access`](../access/README.md): `AccessViewsIT` checks which personas are offered this view and may open it.

## Not covered

- Module log downloads (they need a running module). Only the message for a missing module selection is checked.
