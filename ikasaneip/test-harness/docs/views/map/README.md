![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Map

| | |
|---|---|
| **Route** | `/map` |
| **Dashboard class** | `ui/visualisation/view/MapView.java` |
| **How a user gets here** | Only by its address: the side menu has no item for it and no dashboard screen links to it. The tests open the route directly. |

The view holds one component, `D3MapView`, which draws a map in the browser with D3 (the script `frontend/html/map.js`).

## Tests

No functional tests cover this view directly.

## Also exercised by

- [`visualisation`](../visualisation/README.md): `viewsWithoutAMenuItemOpen` of `RoutingIT` opens `map` as an administrator and checks that it opens without a page-not-found message or an error notification, and that its canvas (`#map-canvas`) is there.

## Not covered

- Access: the view checks no authorities on entry, so any logged-in user may open it. Whether that is intended is an open question, and no test asserts either way.
- What the map draws: the test checks that the canvas is there, not what is on it.
