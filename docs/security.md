![IKASAN](../ikasaneip/developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Security

Who can get in, what they may do, and what they see.

## Logging in

One filter chain (`org.ikasan.dashboard.security.SecurityConfiguration`) serves browsers and REST clients.

| Client | How |
|---|---|
| Browser | Form login at `/login`, then a session. The link a user was on the way to is kept (`CustomRequestCache`) |
| REST | `POST /authenticate` with a username and password gives a token. Send it as `Authorization: Bearer ...`. Tokens are read only under `/rest` (`JwtRequestFilter`) |
| REST, simple clients | HTTP basic |

Users are local, or come from LDAP directories set up in the dashboard and synchronised on a schedule.

Open without a login: static files, `/authenticate`, `/isAuthenticated`, Swagger, and `/actuator/**`. CSRF protection is off in Spring Security.

## Settings to change in every deployment

| Setting | Why |
|---|---|
| `security.jwt.token.secret-key` | Signs the REST tokens. **If it is not set, a fixed value from the source code is used, and anyone could make a valid token.** `jwt.secret`, in the shipped file, is not read by any code |
| The password of `admin` | A new datastore starts with a known one |
| `rest.module.password`, `ikasan.dashboard.extract.password`, `solr.password`, `datasource.password` | The shipped values are examples |
| Access to `/actuator/**` | It needs no login, and the shipped file exposes `refresh`, `health` and `info`. Limit it in the network, or change `management.endpoints.web.exposure.include` |
| `dashboard.security.mode` | Leave it at `production`. `test` switches off the redirect of users who are not logged in |

## Users, roles, policies

```mermaid
flowchart LR
    U[User] --> P["Principal<br/>(the user's own, or a group)"]
    P --> R[Role]
    R --> A["Policy<br/>= authority, e.g. wiretap-read"]
    R --> M["Modules the role covers"]
    R --> J["Job plans the role covers"]
```

An authority is `<area>-read`, `-write` or `-admin`. `ALL` allows everything. The names the code checks are in `ui/util/SecurityConstants`; those a new dashboard starts with are in `persistence-initialisation/src/main/resources/baseline-security/policies.json`.

| Starting role | Meant for |
|---|---|
| `ADMIN` | `ALL` |
| `User` | Read only, without the scheduler |
| `AdminUser` | Administration of most areas, without `ALL` |
| `WriteUser` | Changing, not administering |
| `RESTAccess` | Modules and REST clients (`WebServiceAdmin`) |

## Checking authorities

**The filter chain only checks that a user is logged in.** The rest is up to the code:

| Where | How |
|---|---|
| A view | In `beforeEnter`: `ComponentSecurityVisibility.hasAuthorisation(...)`, and send the user away if it fails |
| A button or menu item | `ComponentSecurityVisibility.applySecurity(...)` hides it, `applyEnabledSecurity(...)` disables it |
| A REST method | `@PreAuthorize("hasAnyAuthority(...)")` |

Hiding a menu item protects nothing: the view behind it can be opened by its address. A view that is open to all on purpose says so in its class comment, and the audit of the test harness lists views without a check.

## Limiting what a user sees

An authority says what a user may do; the role's modules and job plans say to what.

- **Modules.** `SecurityUtils.getAccessibleModules`. The authorities `wiretap_all_modules-*`, `error_all_modules-*`, `exclusion_all_modules-*` and `replay_all_modules-*`, and `ALL`, cover every module.
- **Job plans.** `SecurityUtils.getAccessibleJobPlans` and `canAccessAllJobPlans`. The `scheduler-all-*` authorities, and `ALL`, cover every plan.

**A new screen, link or export that shows module or job plan data must apply the same limit**, as well as its authority check.

## REST authorities

Nearly all `/rest` methods need `ALL` or `WebServiceAdmin`. Some reads also accept `ReadBlueConsole` or `WriteBlueConsole`. They do not limit by module or job plan, so give `WebServiceAdmin` to systems and not to people.
