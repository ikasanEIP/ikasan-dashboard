![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Swagger view (`csrf`)

| | |
|---|---|
| **Route** | `/csrf` |
| **Dashboard class** | `ui/administration/view/SwaggerView.java` |
| **How a user gets here** | Only by its address: the side menu has no item for it and no dashboard screen links to it. The **Swagger UI** button in the header opens `/swagger-ui.html` in a new tab, which is not this route. The tests open the route directly. |

The class is named for Swagger, but the view adds no content of its own: it is an empty page inside the application layout. On entry it admits users who hold a user directory authority (read, write or admin) or `ALL`, and sends anyone else to their landing page.

## Tests

No functional tests cover this view directly.

## Also exercised by

- [`visualisation`](../visualisation/README.md): `viewsWithoutAMenuItemOpen` of `RoutingIT` opens `csrf` as an administrator and checks that it opens without a page-not-found message or an error notification.

## Not covered

- Access: the view admits the user directory authorities, not an administration or REST authority. Whether that is intended is an open question, and no test asserts either way: the one test opens the view as an administrator, and `expectations/access/views.yaml` does not list it.
- The Swagger UI page (`/swagger-ui.html`) and the header button that opens it.
