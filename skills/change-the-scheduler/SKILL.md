---
name: change-the-scheduler
description: Change the Ikasan scheduler: job plans, job plan instances, the context machine, scheduler agents. Use for work under job-orchestration/ or the scheduler views of the dashboard.
---

# Change the scheduler

**Use this when** the change is to job plans, job plan instances, how jobs are run, or the scheduler's screens.

## The words

| Word | Means |
|---|---|
| Job plan (in code: context template) | A set of jobs and what each waits for. It may hold child plans |
| Instance (context instance) | One run of a job plan |
| Context machine | The part that runs an instance: it decides which job may start, and reacts to each job's result |
| Agent | The program on another machine that runs a job's command. The dashboard sends it a job and waits for its report |
| Command job, scheduled job, file job, global event | The job types. Only command jobs are sent to an agent by the dashboard; a scheduled or file job is fired by the agent itself |

## Where things are

Under `ikasaneip/job-orchestration/`: `model` (the plan and its parts), `core` (the context machine), `service`, `provision` (sending jobs to agents), `rest` (the REST controllers), `notification` (emails). The screens are in `ikasaneip/visualisation/dashboard/src/main/java/org/ikasan/dashboard/ui/scheduler/`.

Read first: the section "Scheduler" of `ikasaneip/test-harness/README.md`. It explains how the tests run an instance, the fake agent, and the job plans the tests use.

## Steps

### 1. Make the change

For a change to a screen, follow `skills/change-the-dashboard-ui/SKILL.md` as well.

Two things have caused faults here before. Check your change against both:
- **Order.** A job's `RUNNING` update must be saved before its `COMPLETE` update. State changes are delivered in order for that reason; do not hand them to several threads.
- **Reading back what was just written.** On MongoDB, search is about a second behind. Code that saves a job and then looks it up must query the collection (see `skills/change-persistence-or-rest/SKILL.md`).

### 2. Run the unit tests of the module you changed, and install it

```bash
cd ikasaneip
mvn -Pall test -pl job-orchestration/<module>
mvn -Pall install -pl job-orchestration/<module> -DskipTests
```

### 3. Rebuild the dashboard jar and run the scheduler's end-to-end tests

```bash
mvn -Pall install -pl visualisation/dashboard -DskipTests
mvn -Pall,e2e verify -pl test-harness -Dharness.include=scheduler
mvn -Pall,e2e verify -pl test-harness -Dharness.include=scheduler -Dharness.env=compose-solr
```
About ten minutes each. No job's command is really run: a stand-in agent inside the tests answers the dashboard and reports each job's result.

### 4. Add or change tests

Follow `skills/keep-the-test-harness-current/SKILL.md`. For the scheduler there are two kinds of test, and a change often needs both:

| Kind | Where | Use it for |
|---|---|---|
| A test of a screen | `test-harness/src/test/java/org/ikasan/testharness/it/scheduler/*IT.java` | what an operator sees and clicks |
| A run scenario, in YAML | `test-harness/expectations/scheduler/plan-runs/*.yaml` | what a plan does when it runs: order, what waits for what, failure and recovery |

A run scenario needs no Java. Its format is in `ikasaneip/test-harness/README.md`, "Your own job plans".

**A new action or job type that customers will use** also needs a step in the run-scenario language (`test-harness/src/main/java/org/ikasan/testharness/scheduler/PlanRun.java`), or their scenarios cannot use it.

### 5. A job plan for the test

Tests use the job plans under `test-harness/data/jobplans/`. To test something an existing plan does not show, add a plan. Do not change a plan another test uses.
- Copy the nearest existing plan's folder and rename it.
- Its description must not contain another plan's name: rows are found by their text.
- Add it to the table in `ikasaneip/test-harness/README.md`, "Job plan fixtures".

## Common mistakes

- **Changing a job plan that other tests use.** Their expectations then fail.
- **Running the scheduler tests on one datastore.** Several scheduler faults showed on one only.
- **A test that passes because an earlier test left what it needs.** Have the test create its own instance.
- **A new screen with no authority check** (`skills/change-the-dashboard-ui/SKILL.md`, step 2c).
