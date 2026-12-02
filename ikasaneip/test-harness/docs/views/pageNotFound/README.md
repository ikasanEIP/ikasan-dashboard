![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Page not found

| | |
|---|---|
| **Route** | `/pageNotFound` |
| **Dashboard class** | `ui/general/component/PageNotFoundView.java` (unknown routes are handled by `ui/general/component/RouteNotFoundView.java`) |
| **How a user gets here** | Not from a menu. The dashboard sends a user here from a link to something it cannot find: an exclusion link with an unknown id, or a link to the visual job plan editor that it cannot draw. A route the dashboard does not have shows the same page from `RouteNotFoundView`. |

The page shows an image and the message "Oops something went wrong. That page could not be loaded." `RouteNotFoundView` draws the same image and message for a route that does not exist. It sets the status 404, but the browser receives 200 (see "Not covered").

## Tests

1 test method.

### `general/RoutingIT`

Routes that no other test class reaches. The test of an unknown route is described here; the class's other tests are in [`exclusion`](../exclusion/README.md) and [`visualisation`](../visualisation/README.md).

#### `unknownRouteIsNotFound`

Opens `noSuchView`, a route the dashboard does not have. The message "That page could not be loaded." must be shown, and Vaadin's own "Could not navigate" text must not be.

- **Tags:** `routing`

## Also exercised by

- [`exclusion`](../exclusion/README.md): `unknownExclusionIsNotFound` opens an exclusion link with an unknown id and must be shown this page.
- [`jobTemplateManagement`](../jobTemplateManagement/README.md): `badEditorLinksAreNotFound` of `JobPlanEditorIT` opens editor links to plans and child plans that do not exist and must be shown this page.

## Not covered

- The http status of an unknown route. It is 200, not 404: Vaadin answers every address with its application shell and resolves the route afterwards, so the status `RouteNotFoundView` sets does not reach the browser.
- A way back. The page is not inside the dashboard's layout: it has no menu and no link.
