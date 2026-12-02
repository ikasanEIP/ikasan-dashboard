# Dashboard acceptance tests

Runs the Ikasan Dashboard test harness on this project's own data. There is no Java here: the tests come from the harness jar, and this project supplies the data and what to expect of it.

## Run

You need Docker, Java 25 and Maven, and a Maven repository that has `org.ikasan:ikasan-test-harness` and `org.ikasan:ikasan-dashboard` at the version in `pom.xml` (`ikasan.version`).

```bash
mvn -q exec:java -Dexec.args="validate"     # check this project's files; starts nothing
mvn verify                                  # MongoDB
mvn verify -Dharness.env=compose-solr       # Solr
```

A run starts a throwaway datastore and dashboard, wipes the datastore, loads the dataset, runs the tests and writes `target/reporting-labs/index.html`. Nothing leaves this machine. The report, its screenshots and traces contain this project's data.

## Using an AI agent

An AI coding agent can write the expectations for data and job plans you add. Tell it to read `AGENTS.md`: it lists the skills in `skills/`, which are plain Markdown steps any agent can follow, whichever model or tool it is. It needs only to read and write files here and run the commands below.

```bash
mvn -q exec:java -Dexec.args="describe"               # what is here, and what has no expectations yet
mvn -q exec:java -Dexec.args="describe dataset"       # every event as the dashboard shows it
mvn -q exec:java -Dexec.args="describe plan <NAME>"   # a job plan's jobs and what each waits for
```

Review what it writes. Expectations state what you want the dashboard to do: the agent can read that from the data for searches, but for job plan failures and for who may see what, it is told to ask you.

## What is here

| Path | What it is |
|---|---|
| `config/harness.yaml` | this project's settings: the dataset to load, images from another registry, ports |
| `data/baseline/manifest.yaml` | the datasets; each is a folder of NDJSON files, one document per line |
| `data/personas.yaml` | optional: users with narrower access than admin, for the access tests |
| `data/jobplans/` | optional: job plans, as zips exported from a dashboard (or unpacked) |
| `expectations/` | the scenarios: what to search for or open, and what must be shown |
| `AGENTS.md`, `skills/` | instructions for AI agents: how to write and check expectations |
| `expectations/scheduler/plan-runs/` | runs of the job plans: what fires, how chosen jobs end, operator steps, and what must have happened |

The dataset `sample` and its expectations are a starting point: replace them with your own.

- **Times** are written as tokens (`{{now-5m}}`, `{{today@09:00}}`), so the data is always recent. `{{now-5m|table}}` in an expectation is that time as the grids show it.
- **Each test reads one expectations file** and is skipped when the file is not here. The harness README lists them ("Running on your own data"), and its own `expectations/` folder has a worked example of each.
- **Grid rows** in an expectation give a value for every column, so a row cannot be half checked.
- **Job plans** are run without running any command: the harness stands in for the plans' agents, and a scenario says how jobs end. That checks the plan (dependencies, order, recovery), not the scripts. `daily-orders.yaml` shows the format; the harness README ("Your own job plans") lists every step.
- **Capturing data** from an environment that has it: `mvn -q exec:java -Dexec.args="capture my-dataset wiretap,error"` writes `data/baseline/my-dataset/` and prints the manifest entry. Review it before committing.
