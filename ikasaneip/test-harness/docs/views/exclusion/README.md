![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Exclusion

| | |
|---|---|
| **Route** | `/exclusion/<id>` |
| **Dashboard class** | `ui/general/component/HospitalView.java` |
| **How a user gets here** | By a link that carries the exclusion's id, such as `exclusion/harness-module-a:exclusion:err-0003`. No dashboard screen links here; the tests open the route directly. |

The view shows one exclusion on a page of its own: its module, flow, event id, error URI, error action and time, the excluded event, and the details of its error on a second tab. It offers **Resubmit** and **Ignore** to users who may action exclusions. A user who may not search exclusions, or may not see the exclusion's module, is sent to their landing page, and an id that matches no exclusion is sent to [`pageNotFound`](../pageNotFound/README.md). The search view shows exclusions in a dialog of its own (`HospitalDialog`), not in this view.

## Tests

5 test methods.

### `general/RoutingIT`

Routes that no other test class reaches. The tests of the exclusion link are described here; the class's other tests are in [`pageNotFound`](../pageNotFound/README.md) and [`visualisation`](../visualisation/README.md). The tests that open a baseline exclusion first write the baseline's exclusions back to the store, because `ExclusionLifecycleIT` replaces the ones it actions.

#### `exclusionLinkOpensTheExclusion`

Opens the link of a baseline exclusion as an administrator. The excluded event's text, `ORDER-903`, must be visible, and the page-not-found message must not be shown.

- **Tags:** `routing`, `smoke`
- **Data:** the exclusion `harness-module-a:exclusion:err-0003` of the baseline dataset `core`.

#### `unknownExclusionIsNotFound`

Opens `exclusion/harness-module-a:exclusion:no-such-error`, an id that matches no exclusion. The message "That page could not be loaded." must be shown.

- **Tags:** `routing`

#### `exclusionLinkIsRefusedToUsersWhoMayNotSearchExclusions`

Opens the link of the baseline exclusion as a user who has no search access at all. The excluded event's text must not be shown, and the user must land on the home dashboard.

- **Tags:** `routing`, `access`
- **Persona:** `access-admin-reader`
- **Data:** the exclusion `harness-module-a:exclusion:err-0003` of the baseline dataset `core`.

#### `exclusionLinkIsRefusedToUsersWhoMayNotSeeItsModule`

Opens the same link as a user who may search exclusions but has no modules assigned. The excluded event's text must not be shown, and the user must land on the dashboard (its Flow Status panel is visible).

- **Tags:** `routing`, `access`
- **Persona:** `access-exclusions-no-modules`
- **Data:** the exclusion `harness-module-a:exclusion:err-0003` of the baseline dataset `core`.

#### `exclusionLinkOpensForUsersOfItsModule`

Opens the same link as a user who may search the exclusions of `harness-module-a` only. The excluded event's text, `ORDER-903`, must be visible.

- **Tags:** `routing`, `access`
- **Persona:** `access-exclusions-module-a`
- **Data:** the exclusion `harness-module-a:exclusion:err-0003` of the baseline dataset `core`.

## Also exercised by

Nothing else.

## Not covered

- **Resubmit** and **Ignore** from this view: the lifecycle tests in [`Search`](../Search/README.md) action exclusions from the search view's dialog.
- The fields other than the excluded event, the error tab and the download button.
