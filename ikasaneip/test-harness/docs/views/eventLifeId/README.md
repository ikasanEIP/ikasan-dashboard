![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Event life id

| | |
|---|---|
| **Route** | `/eventLifeId/<id>` |
| **Dashboard class** | `ui/general/component/EventLifeIdDeepLinkView.java` |
| **How a user gets here** | The event id of a wiretap is a link to this view, both in the search results and in the wiretap dialog. The link opens in a new browser tab. |

The view searches the wiretaps, errors and exclusions of all time for one event life id, and shows what it finds in the same results grid as the search view, without the search form.

## Tests

1 test method, 2 scenarios.

### `search/EventLifeIdIT`

The view opened by link for events of the baseline dataset. Read-only.

#### `eventLifeId` (data-driven)

Opens `eventLifeId/<id>` for the scenario's id and waits for the results. The search must report at least the scenario's minimum total, and the event's own row must be in the grid. Other rows are allowed: the id is searched as a term, and the backends split ids with hyphens differently.

- **Tags:** `search`, `portable`
- **Expectations:** `expectations/search/event-life-id.yaml`
- **Data:** the wiretap `EVT-A-001` and the error `EVT-ERR-004` of the baseline dataset `core`.
- **Scenarios:**
  - `wiretap event by event life id` (`smoke`, `wiretap`): `EVT-A-001`
  - `error event by event life id` (`error`): `EVT-ERR-004`

## Also exercised by

- [`login`](../login/README.md): `deepLinkIsRestoredAfterLogin` asks for `eventLifeId/EVT-A-001` before logging in and must land on it afterwards.
- [`Search`](../Search/README.md): `aWiretapShowsItsDetailsAndEvent` checks that the wiretap dialog's event id links to this view, without following the link.

## Not covered

- An exclusion found by its event life id: the view searches exclusions too, but the scenarios cover a wiretap and an error.
- Access: the view class checks no authorities on entry, and no test opens it as a persona. What a user with narrower access than an administrator sees here is not asserted.
