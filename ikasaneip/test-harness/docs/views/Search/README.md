![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Search

| | |
|---|---|
| **Route** | `/Search` |
| **Dashboard class** | `ui/search/view/SearchView.java` |
| **How a user gets here** | The **Search** item of the side menu. The menu offers it, and the view opens, for users who hold a search authority (read, write or admin), scheduler write, or `ALL`. |

The search view finds wiretap, error, exclusion (hospital) and replay events in a time window, with an optional search term. A result opens in a dialog for its type, the results can be exported, and exclusions and replay events can be actioned from here, one at a time or several together.

## Tests

22 test methods, 13 scenarios.

### `search/SearchIT`

Searches for each type of event, alone and together, against the baseline dataset. Read-only.

#### `search` (data-driven)

Opens the search view, sets the scenario's time window, entity types and search term, and searches. A scenario may then filter the result grid by a column. What the scenario gives must hold: the total the search reports, the rows of the grid (exactly those rows when the scenario says `rowsExact`), or that every row is of one of the given entity types.

- **Tags:** `search`, `portable`
- **Expectations:** `expectations/search/wiretap.yaml`, `expectations/search/error.yaml`, `expectations/search/exclusion.yaml`, `expectations/search/replay.yaml`, `expectations/search/combined.yaml`
- **Data:** the baseline dataset `core`: its 12 wiretaps, 5 errors, 3 exclusions and 4 replay events of `harness-module-a` and `harness-module-b`.
- **Scenarios:**
  - From `wiretap.yaml`:
    - `all wiretaps in the last day` (`smoke`, `wiretap`)
    - `wiretaps by payload term` (`wiretap`)
    - `wiretaps for a module via the grid filter` (`wiretap`)
    - `nothing before the data window` (`wiretap`)
  - From `error.yaml`:
    - `all errors in the last day` (`smoke`, `error`)
    - `errors for the payment module` (`error`)
  - From `exclusion.yaml`:
    - `all exclusions in the last day` (`smoke`, `exclusion`)
    - `exclusions for the payment module` (`exclusion`)
    - `exclusions outside the time window` (`exclusion`)
  - From `replay.yaml`:
    - `all replay events in the last day` (`smoke`, `replay`)
    - `replay events for the order module` (`replay`)
  - From `combined.yaml`:
    - `wiretaps and errors together` (`wiretap`, `error`)
    - `every entity type together` (`wiretap`, `error`, `exclusion`, `replay`)

### `search/EventDetailsIT`

The dialogs that show an event found by search, and the exports of the search results. Read-only. Each test reads one named scenario of `expectations/search/event-details.yaml` and is skipped when that scenario is left out.

#### `aWiretapShowsItsDetailsAndEvent`

Searches the wiretaps of the last day and opens the scenario's row by double-click. The dialog must show the scenario's field values, the event id as a link to `eventLifeId/<id>`, and the event as stored. For an XML event the format selector is checked: XML lays the event out over several lines, JSON leaves that layout as it is, and None shows the event as stored again. The download button must give a file named `wiretap.txt` holding the event, and the button that opens the event in its own window must show the same event there.

- **Tags:** `search`, `portable`, `smoke`
- **Expectations:** `expectations/search/event-details.yaml`, scenario `wiretap dialog`
- **Data:** the wiretap `EVT-A-001` of the baseline dataset `core`.

#### `anErrorShowsItsDetailsAndEvent`

Searches the errors of the last day and opens the scenario's row. The dialog must show the scenario's field values and, first, the error's details; its download button must give a file named `error.txt` holding those details. The **Error Event Payload** tab must show the event that failed, with the same format selector check as for a wiretap, and the **Error Details** tab must show the details again.

- **Tags:** `search`, `portable`, `smoke`
- **Expectations:** `expectations/search/event-details.yaml`, scenario `error dialog`
- **Data:** the error `err-0001` of the baseline dataset `core`.

#### `anExclusionShowsItsEventAndTheErrorItWasMadeFor`

Searches the exclusions of the last day and opens the scenario's row. The dialog must show the excluded event first. Its **Error Details** tab must show the details of the error the exclusion was made for, and still show them as stored after the format is set to XML and back to None. The **Exclusion** tab must show the excluded event again, with the format selector check.

- **Tags:** `search`, `portable`
- **Expectations:** `expectations/search/event-details.yaml`, scenario `exclusion dialog`
- **Data:** the exclusion of `err-0001` in the baseline dataset `core`, and the error it was made for.

#### `searchResultsExportAsCsv`

Runs the scenario's search and presses the CSV export button above the results. The file's header must be `ModuleName`, `FlowName`, `ComponentName`, `Type`, `ErrorMessage`, `Payload`, `Event Id`, `Timestamp`. It must hold one row for each event the search finds, and the rows the scenario names must start with the columns it gives.

- **Tags:** `search`, `portable`
- **Expectations:** `expectations/search/event-details.yaml`, scenario `export`
- **Data:** the wiretaps and errors of the baseline dataset `core`.

#### `searchResultsExportAsAZipOfOneJsonFilePerEvent`

Runs the scenario's search and presses the ZIP download button above the results. The ZIP must hold as many files as the search finds events, with a JSON file named after each event (`..._<type>_<event id>_<number>.json`). The files the scenario names must hold the values it gives.

- **Tags:** `search`, `portable`
- **Expectations:** `expectations/search/event-details.yaml`, scenario `export`
- **Data:** the wiretaps and errors of the baseline dataset `core`.

#### `anEmptySearchHasNothingToExport`

Runs the scenario's search, which must find nothing, and presses the ZIP download button. The notification "There are no records to download!" must be shown. The CSV export button is not pressed.

- **Tags:** `search`, `portable`
- **Expectations:** `expectations/search/event-details.yaml`, scenario `nothing to export`

### `search/JsonEventDetailsIT`

The JSON format of the event dialog. The baseline's events are XML, so the test adds a wiretap whose event is JSON and removes it afterwards.

#### `aJsonEventIsLaidOutAsJson`

Writes a wiretap `EVT-JSON-001` of `harness-module-a` to the store, searches the wiretaps until it is found, and opens it. The dialog must show the event as stored. With the format set to JSON the event must be laid out over several lines and still be the same JSON; with None it must be shown as stored again.

- **Tags:** `search`, `wiretap`, `mutating`

### `search/ExclusionLifecycleIT`

Resubmitting and ignoring exclusions from the search view: one from its dialog, or several from the results. A fake Ikasan module stands in for `harness-module-a` and `harness-module-b` and records what the dashboard asks of it. An action replaces the exclusion in the store with an `exclusionEventAction` document of the same id, so before each test the baseline's exclusions are written back and searched for.

#### `resubmitAnExclusionFromItsDialog`

Opens the exclusion `EVT-ERR-005 / err-0005`. The dialog must show its module, flow, event id and error URI, the error action `ExcludeEvent` taken from the error it was made for, and that error's text on the **Error Details** tab. Pressing **Resubmit** asks for a comment and refuses an empty one. With a comment, a success notification must be shown, the module must receive `PUT /harness-module-b/rest/resubmission` naming the module, flow, error URI, the action `resubmit` and the user, the store must hold an action with the comment, the user and the excluded event, and the exclusion must leave the search results.

- **Tags:** `search`, `exclusion`, `mutating`, `smoke`
- **Data:** the exclusion of `err-0005` (`harness-module-b`) in the baseline dataset `core`, and its error.

#### `ignoreAnExclusionFromItsDialog`

Opens the exclusion `EVT-ERR-001 / err-0001`, presses **Ignore** and gives a comment. A success notification must be shown, the module must receive a resubmission request with the action `ignore`, the store must hold an action recorded as ignored with the comment and the excluded event, and the exclusion must leave the search results.

- **Tags:** `search`, `exclusion`, `mutating`
- **Data:** the exclusion of `err-0001` (`harness-module-a`) in the baseline dataset `core`.

#### `aResubmissionTheModuleRejectsLeavesTheExclusion`

Makes the fake module answer resubmission requests with HTTP 500, then resubmits the exclusion `EVT-ERR-003 / err-0003` from its dialog. An error notification must be shown. The module must have been asked, no action may be recorded, and the exclusion must still be in the search results.

- **Tags:** `search`, `exclusion`, `mutating`
- **Data:** the exclusion of `err-0003` (`harness-module-a`) in the baseline dataset `core`.

#### `resubmitSelectedExclusionsInBulk`

Ticks the two exclusions of `harness-module-a`, presses the bulk resubmit button and gives a comment. The notification "successfully resubmitted 2 exclusions" must be shown and the module must receive one resubmission request for each. Both must be recorded as resubmitted with the comment and their excluded events, and both must leave the search results while the third exclusion stays.

- **Tags:** `search`, `exclusion`, `mutating`
- **Data:** the three exclusions of the baseline dataset `core`.

#### `ignoreSelectedExclusionsInBulk`

Ticks the exclusion of `err-0005`, presses the bulk ignore button and gives a comment. The notification "successfully ignored 1 exclusions" must be shown, the module must receive a request with the action `ignore`, the action must be recorded with the comment and the excluded event, and the exclusion must leave the search results.

- **Tags:** `search`, `exclusion`, `mutating`
- **Data:** the exclusion of `err-0005` (`harness-module-b`) in the baseline dataset `core`.

#### `aBulkActionNeedsASelection`

Presses the bulk resubmit button with no exclusion ticked. The notification "at least one record must be selected!" must be shown and the module must receive nothing.

- **Tags:** `search`, `exclusion`, `mutating`

#### `anExclusionWhoseErrorHasGoneCanStillBeActioned`

Adds an exclusion `err-0099` whose error is not in the store, and opens it. The dialog must show its error URI and an empty error action. Resubmitting it with a comment must succeed: the notification is shown, the module is asked and the action is recorded. The test removes what it added.

- **Tags:** `search`, `exclusion`, `mutating`

#### `anExclusionOfAModuleTheDashboardDoesNotKnowIsLeftAlone`

Adds an exclusion of `harness-module-unknown`, a module the dashboard holds no details of, and resubmits it from its dialog. The notification "The dashboard has no address for module [harness-module-unknown]" must be shown and the dialog's **Resubmit** button must be usable again. No module may be asked and no action may be recorded. The test removes what it added.

- **Tags:** `search`, `exclusion`, `mutating`

#### `aBulkActionStopsAtAModuleTheDashboardDoesNotKnow`

Adds the same exclusion of `harness-module-unknown`, ticks it and presses the bulk ignore button with a comment. The same notification must be shown, no module may be asked and no action may be recorded. The test removes what it added.

- **Tags:** `search`, `exclusion`, `mutating`

### `search/ReplayLifecycleIT`

Replaying replay events from the search view to a target module: one from its dialog, or several from the results. The target is a fake Ikasan module that records the requests it receives. Each test starts from a search of the replay events of the last day. A replay leaves the replay event as it is and writes a `replay_audit` document; no screen shows these, so the tests read them from the store.

#### `replayAnEventFromItsDialog`

Opens the replay event `EVT-RPL-001`; the dialog must show its module, flow and event id. Pressing **Replay** opens a form in which the target module URL, username, password and comment are each required. With the form filled in, the notification "replay complete" must be shown. The target must receive `PUT /harness-module-a/rest/replay` with the module, flow and user, the event's stored payload (base64 encoded) and the credentials typed into the form. A new replay audit must record the success, the user, the comment and the target.

- **Tags:** `search`, `replay`, `mutating`, `smoke`
- **Data:** the replay event `EVT-RPL-001` of the baseline dataset `core`.

#### `aReplayTheTargetRejectsIsReportedAndAudited`

Replays `EVT-RPL-001` from its dialog with a wrong password for the target. The notification "Issue replaying event" must be shown. The target must have received one request, and a new replay audit must record the failure.

- **Tags:** `search`, `replay`, `mutating`
- **Data:** the replay event `EVT-RPL-001` of the baseline dataset `core`.

#### `replaySelectedEventsInBulk`

Ticks the replay events `EVT-RPL-002` and `EVT-RPL-004`, one of each module, presses the bulk replay button and fills in the form. The notification "replay complete" and a **Replay Manifest** dialog saying "All replay events were successful." must be shown. The target must receive both events' payloads, each under its own module name, and two new replay audits must record success.

- **Tags:** `search`, `replay`, `mutating`
- **Data:** the replay events `EVT-RPL-002` and `EVT-RPL-004` of the baseline dataset `core`.

#### `aBulkReplayWithFailuresShowsAnErrorManifest`

Ticks the replay event `EVT-RPL-002` and replays it in bulk with a wrong password for the target. The **Replay Manifest** dialog must say "One or more replay events failed to replay successfully.", and the target must have received one request.

- **Tags:** `search`, `replay`, `mutating`
- **Data:** the replay event `EVT-RPL-002` of the baseline dataset `core`.

#### `aBulkReplayNeedsASelection`

Presses the bulk replay button with no replay event ticked. The notification "at least one record must be selected!" must be shown and the target must receive nothing.

- **Tags:** `search`, `replay`, `mutating`

## Also exercised by

- [`access`](../access/README.md): `AccessSearchIT` checks, for each persona, which entity types the form offers, what a search finds, and whether the actions on exclusions and replay events are offered. `AccessViewsIT` checks who is offered the Search menu item and who may open the view by link.
- [`ingestion`](../ingestion/README.md): `IngestionIT` searches for, and opens, wiretaps, an error with its exclusion, and a replay event that were sent to the dashboard as modules send them.
- [`login`](../login/README.md): `deepLinkIsRestoredAfterLogin` asks for this route before logging in and must land on it afterwards.

## Not covered

- A negated search (the form's negate checkbox): no scenario sets `negate`.
- The search help dialog.
- The select-all button above the results.
