# Reference: where things are

All paths are from the repository root. The Maven build is under `ikasaneip/`; run `mvn` from there.

## Modules

| Path | Holds |
|---|---|
| `ikasaneip/visualisation/dashboard/` | The dashboard application: the user interface, security configuration, and the jar that runs |
| `ikasaneip/persistence/mongo/` | Data access for MongoDB (`Mongo...DaoImpl`). Its index definitions are in `ikasaneip/persistence/mongo/src/main/resources/mongo/indexes/` |
| `ikasaneip/persistence/solr/solr-client/` | Data access for Solr (`Solr...DaoImpl`) |
| `ikasaneip/persistence/solr/solr-distribution/` | The Solr configset (schema) the dashboard's core is made from |
| `ikasaneip/persistence/persistence-initialisation/` | The data a new dashboard starts with: users, roles, policies |
| `ikasaneip/rest/rest-dashboard/` | The REST controllers under `/rest`, and the token login (`/authenticate`) |
| `ikasaneip/job-orchestration/` | The scheduler: job plan model, the context machine that runs an instance, provisioning to agents, its own REST controllers |
| `ikasaneip/test-harness/` | The end-to-end tests, their data and expectations, and their documentation |
| `ikasaneip/test-harness/customer-template/` | A project a customer copies to run the harness on their own data. It has its own `AGENTS.md` and skills, for the customer's agent, not for this work |

## Inside the dashboard module

Paths below are under `ikasaneip/visualisation/dashboard/src/main/`.

| Path | Holds |
|---|---|
| `java/org/ikasan/dashboard/ui/<area>/view/` | Views: one class per address, marked `@Route` |
| `java/org/ikasan/dashboard/ui/<area>/component/` | Dialogs, widgets and grids used by the views |
| `java/org/ikasan/dashboard/ui/layout/IkasanAppLayout.java` | The frame around every view, and the side menu |
| `java/org/ikasan/dashboard/ui/util/SecurityConstants.java` | The names of the authorities the views check |
| `java/org/ikasan/dashboard/ui/util/ComponentSecurityVisibility.java` | The checks themselves |
| `java/org/ikasan/dashboard/security/SecurityConfiguration.java` | Which addresses need a login, and which are open |
| `resources/ikasanapp_en.properties`, `ikasanapp_ja.properties` | Every text the dashboard shows, in English and Japanese |
| `resources/application.properties` | The dashboard's settings and their defaults |

The areas are `administration`, `dashboard` (the home page), `general`, `scheduler`, `search`, `security` (login), `visualisation`.

## Inside the test harness

Paths below are under `ikasaneip/test-harness/`.

| Path | Holds |
|---|---|
| `README.md` | How the harness works. Read the section that matches your work |
| `src/test/java/org/ikasan/testharness/it/<area>/` | The tests (`*IT.java`) |
| `src/main/java/org/ikasan/testharness/pages/` | Page objects: one per view, the only place that knows the page's elements |
| `src/main/java/org/ikasan/testharness/support/` | Helpers for Vaadin components, grids, the REST api |
| `expectations/` | What each data-driven test expects, as YAML |
| `data/baseline/` | The data loaded before every run |
| `data/jobplans/` | Job plans the scheduler tests use |
| `data/personas.yaml` | Test users with narrower access than admin |
| `docs/views/` | One README per dashboard view: what is tested |

## If you changed X

| You changed | Read | Then run at least |
|---|---|---|
| a view, dialog or grid | `change-the-dashboard-ui`, then `keep-the-test-harness-current` | the tests of that view, on MongoDB and Solr |
| a `Mongo...DaoImpl` or `Solr...DaoImpl` | `change-persistence-or-rest` | that module's unit tests, then the harness tests that use the data, on that datastore |
| a REST controller | `change-persistence-or-rest` | `RestContractIT`, `RestRoundTripIT` |
| anything under `job-orchestration/` | `change-the-scheduler` | the harness tests tagged `scheduler` |
| a test, a page object or an expectation file | `keep-the-test-harness-current`, then `document-the-tests` | that test, on both datastores |
| a text in `ikasanapp_en.properties` | `change-the-dashboard-ui` | search the harness for the old text |
