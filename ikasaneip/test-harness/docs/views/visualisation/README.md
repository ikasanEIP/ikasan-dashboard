![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Visualisation

| | |
|---|---|
| **Route** | `/visualisation` |
| **Dashboard class** | `ui/visualisation/view/GraphView.java` |
| **How a user gets here** | Only by its address: the side menu has no item for it and no dashboard screen links to it. The tests open the route directly. |

The view draws a module and its flows, starting with the first module the dashboard knows of. It has a tools slider that lists the modules, and the business streams when these [are active](../../../../../docs/features.md#when-business-streams-are-active), and a search slider with the search form. [`visualisationTab`](../visualisationTab/README.md) draws with the same component, for the module, flow or business stream named in a link.

## Tests

1 test method.

### `general/RoutingIT`

Routes that no other test class reaches. The test of the views that have no menu item is described here; the class's other tests are in [`exclusion`](../exclusion/README.md) and [`pageNotFound`](../pageNotFound/README.md).

#### `viewsWithoutAMenuItemOpen`

As an administrator, opens `map`, `visualisation` and `csrf` in turn. On each, the address must stay on that route, the logout button of the application layout must be visible, the page-not-found message must not be shown, and there must be no error notification. The map must show its canvas (`#map-canvas`), and the module graph must show its tools panel (the Business Streams tab). The `csrf` view has no content to check.

- **Tags:** `routing`

## Also exercised by

- [`designer`](../designer/README.md): `aStreamMovedToAnotherEnvironmentIsRecognised` uploads a business stream in the tools slider.

## Not covered

- Access: the view checks no authorities on entry, so any logged-in user may open it. Whether that is intended is an open question, and no test asserts either way.
- What the view draws, its search slider, and in its tools slider everything but the upload of a new stream: the test checks only that the view opens without an error.
