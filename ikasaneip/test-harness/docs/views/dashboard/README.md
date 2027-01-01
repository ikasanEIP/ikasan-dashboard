![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Home dashboard

| | |
|---|---|
| **Route** | `/` (empty route) |
| **Dashboard class** | `ui/dashboard/view/DashboardView.java` |
| **How a user gets here** | Logging in, or the **Dashboard** item of the side menu. A user who holds a dashboard authority is also sent here when turned away from a view they may not open. |

The home dashboard shows five widgets: the business streams, the modules and agents, the flows counted by state, a chart of exclusions and actioned exclusions per day, and a chart of error occurrences per minute. The business streams are left out when they [are not active](../../../../../docs/features.md#when-business-streams-are-active), as in a dashboard that runs the scheduler and does not say otherwise. The harness's dashboard runs the scheduler and has them: `docker/dashboard/application-harness.properties` sets `business.stream.enabled=true`.

## Tests

7 test methods.

### `home/HomeDashboardIT`

The widgets against known data. Two fake Ikasan modules are registered for the class: `home-orders` with the flows `Order Intake` (running) and `Order Dispatch` (stopped), and `home-payments` with the flow `Payment Capture` (stopped in error). The tests write the documents they need to the store and remove them afterwards.

#### `flowStatusCountsTheModulesFlowsByState`

Opens the dashboard and refreshes the flow status widget until `Order Intake` is listed as running, `Order Dispatch` as stopped and `Payment Capture` as stopped in error. Then, for every state, the number on the state's counter must equal the number of flows in the list it opens.

- **Tags:** `home`, `mutating`, `smoke`

#### `aFlowStateReportedByItsModuleIsShown`

With `Order Intake` shown as running, the module reports it paused to the dashboard (`PUT /rest/flowStates/cache`). After a refresh the flow must be listed as paused and no longer as running. The test puts the state back.

- **Tags:** `home`, `mutating`

#### `modulesAndAgentsAreListedAndFiltered`

The **Modules and Agents** grid must list both fake modules with their descriptions. Typing "payments" into the widget's filter must leave only `home-payments`, and that row's "view" link must point to an address holding the module's name. The link is not followed.

- **Tags:** `home`, `mutating`

#### `businessStreamsAreListedAndFiltered`

Writes a business stream named "Order to Cash" to the store. The **Business Streams** grid must list it with its name and description, and a filter text that matches no stream must remove it from the grid.

- **Tags:** `home`, `mutating`

#### `aTextOfOneCharacterIsNotSearched`

Writes the same business stream to the store and types texts that are in no stream into the search of the **Business Streams** widget. With one character, also with a space on each side, the grid must list the same streams as with an empty box, and the message "Type at least 2 characters to search" must show under the box. With two characters the grid must be empty, with a **Found in** column and without the message. Once the box is emptied, the grid must list all the streams again.

- **Tags:** `home`, `mutating`

#### `theExclusionsChartCountsAllAndActionedExclusionsPerDay`

Writes an actioned exclusion, ten minutes old, to the store, then refreshes the exclusions chart until both of its series match the store day by day. "Actioned exclusions" must be the day's exclusion actions, and "Exclusions" must be the day's exclusions and exclusion actions together. At least one actioned exclusion must be charted.

- **Tags:** `home`, `mutating`
- **Data:** the chart is compared with every exclusion and exclusion action in the store, which includes the exclusions of the baseline dataset `core`.

#### `theErrorsChartCountsErrorsPerMinute`

Writes two errors, 90 and 150 seconds old, to the store, then refreshes the errors chart until its "Error Occurrences" series matches the store's errors for each minute it charts. At least two errors must be charted.

- **Tags:** `home`, `mutating`
- **Data:** the chart is compared with every error in the store, which includes the errors of the baseline dataset `core`.

## Also exercised by

- [`login`](../login/README.md): the scenario `valid credentials land on the dashboard` of `login` must arrive on this route.
- [`access`](../access/README.md): `AccessViewsIT` checks who is offered the Dashboard menu item and who may open the view. `AccessSchedulerIT` checks that a user without scheduler access who follows a link to a scheduler page lands here.
- [`designer`](../designer/README.md): `theHomeDashboardListsStreamsAndLinksToThem` checks the business streams widget and its link to a stream. `aStreamIsFoundByWhatIsInIt`, `aStreamIsFoundOnceItIsSavedAndNotOnceItIsDeleted` and `aUserFindsOnlyTheStreamsOfTheirModules` check its search. `theDesignerTurnsAwayUsersWithoutBusinessStreamAccess` must land here.
- [`exclusion`](../exclusion/README.md): `exclusionLinkIsRefusedToUsersWhoMayNotSearchExclusions` must land here.

## Not covered

- Downloading a module's log file from the **Modules and Agents** widget (it needs a running module).
- The "view" links in the flow status widget's lists of flows.
- The change password dialog shown to a user who must change their password.
- A dashboard in which business streams are not active: `BusinessStreamsNotActiveTest` of the dashboard covers it without a browser.
