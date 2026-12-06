# Instructions for AI agents

This project tests an Ikasan Dashboard with the Ikasan test harness. There is **no code here**. The project holds data and *expectations*: YAML files that say what the dashboard must show for that data. The tests themselves come from the harness jar.

Your usual job here is to **write expectations** for data or job plans somebody has added. The `skills/` folder says how. Each skill is a plain Markdown file of numbered steps. Read the skill, then follow its steps in order.

You need two abilities only: reading and writing files in this project, and running a shell command.

## The skills

| When | Read |
|---|---|
| The project is new, or how the tests run changes (Docker or not, Solr or MongoDB, which dashboard, datastore, agents or host) | `skills/set-up-the-harness/SKILL.md` |
| A dataset was added or changed under `data/baseline/` | `skills/write-search-expectations/SKILL.md` |
| A job plan was added or changed under `data/jobplans/` | `skills/write-job-plan-runs/SKILL.md` |
| `data/personas.yaml` was added or changed | `skills/write-access-expectations/SKILL.md` |
| You have written expectations and want to check or run them, or a test failed | `skills/check-and-run/SKILL.md` |
| You are not sure what needs doing | run the first command below; its `gaps` list tells you |

Reference for the file formats: `skills/reference/expectations.md` and `skills/reference/plan-runs.md`.

## The commands

Run them in the project folder. None of the first three starts anything; they only read files.

```bash
mvn -q exec:java -Dexec.args="describe"                 # what the project holds, and what has no expectations yet (gaps)
mvn -q exec:java -Dexec.args="describe dataset"         # every event as the dashboard shows it: copy values from here
mvn -q exec:java -Dexec.args="describe plan <NAME>"     # a job plan's jobs and what each waits for
mvn -q exec:java -Dexec.args="describe personas"        # the personas and their policies
mvn -q exec:java -Dexec.args="validate"                 # check every file of the project; run it after every change
mvn -q exec:java -Dexec.args="check" -Dharness.env=remote-solr   # does the browser start here; without Docker: can the installed dashboard be used? changes nothing
mvn verify                                              # run the tests (minutes): see below for which way
```

A run takes one of two ways, chosen once for the project (`README.md`, "Choose how the tests run"):
- **With Docker** (`compose-mongo`, the default, or `compose-solr`): the harness starts a throwaway datastore and dashboard, and stands in for the job plans' agents.
- **Without Docker** (`remote-solr` or `remote-mongo`): an installed dashboard, its datastore and its real scheduler agent, set aside for testing. The harness wipes and reloads the datastore, then restarts the dashboard and the agent with the project's commands. Job plans run their real commands.

`skills/check-and-run/SKILL.md` says how to tell which one this project uses.

Add `--json` inside the quotes of a `describe` command for JSON output.

The commands are shown for a Unix shell; they run the same on Windows. In PowerShell, quote each `-D` argument whole (`mvn -q exec:java "-Dexec.args=describe"`, `mvn verify "-Dharness.env=remote-solr"`), or PowerShell splits it at its dots. `README.md`, "On Windows", has the other forms (environment variables, paths).

The commands need Java 25 and Maven, and a Maven repository that holds the harness (see `README.md`). If a command fails before printing anything from the harness (a Java version error, or a dependency that cannot be found), that is the machine's setup, not your work: stop and tell the person what it printed.

## Rules that always apply

1. **Never invent a value.** Every module name, event id, job name, timestamp and payload in an expectation must be copied from `describe` output. If a value you need is not there, stop and ask the person.
2. **Run `validate` after every file you write or change.** Do not go on while it reports a problem.
3. **An expectation states what should happen.** It is not a record of what the dashboard happened to do. When a test fails, do not edit the expectation to make it pass. Follow `skills/check-and-run/SKILL.md`.
4. **Ask the person when the data cannot tell you.** Each skill marks those points with "Ask the person".
5. **Write only under `expectations/`.** Do not change `data/`, `config/` or `pom.xml` unless the person asks you to. Asking you to set the harness up is such a request, for `config/harness.yaml` and `pom.xml` only (`skills/set-up-the-harness/SKILL.md`).
6. **Do not put real secrets in any file.** A password in a file is only ever encrypted, `ENC(...)` (`README.md`, "Encrypted passwords"); keys and clear passwords stay in the environment or outside the project. Never ask the person for a password, and never print one in a report.
7. **Never start a run without Docker without asking the person.** It wipes the datastore of an installed dashboard and restarts the dashboard and its agent.
