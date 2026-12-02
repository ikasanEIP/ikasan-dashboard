---
name: keep-the-test-harness-current
description: After a change to the Ikasan dashboard, bring the end-to-end test harness in line: add or change tests, page objects, expectation files and fixtures, and run them on both datastores. Use after every change a user or a caller of the REST api could notice.
---

# Keep the test harness current

**Use this after** any change to the dashboard that a user, or a caller of the REST api, could notice. Use it too when a test in the harness fails, and when the change is to the tests alone (a new test, a renamed one, a new scenario): then start at step 3.

The harness is in `ikasaneip/test-harness/`. Its `README.md` explains how it works; this skill says what to do. Paths below are under `ikasaneip/test-harness/` unless they start with `ikasaneip/`.

## Steps

### 1. Write down what changed, as a user would say it

One line per change: "the Users grid has a new column Department", "an exclusion link is refused to users of other modules", "a job can be skipped from the tree view". If you cannot say it that way, the change is internal: go to step 4 and run the tests of the area, to confirm nothing a user sees moved.

### 2. For each line, find what the harness needs

| The change | The harness needs |
|---|---|
| a new view | a test that it opens and shows its content; an access test for who may and may not open it (it needs the answer to "who may open this view": if nobody has given it, write the first test and report the access test as waiting); a README for the view (`skills/document-the-tests/SKILL.md`) |
| a new or changed dialog, button or field | the page object, a test, and the element's id in the dashboard |
| a new or changed grid column | every expectation file with rows of that grid: a row gives a value for every column, so each needs the new one |
| a changed text, title or notification | each expectation or assertion that names it. Search the harness for the old text |
| a changed authority, or who may see something | `data/personas.yaml` if a new kind of user is needed, and `expectations/access/*.yaml` |
| a new REST endpoint | `expectations/rest/endpoints.yaml`, or a test in `RestRoundTripIT` if it changes data |
| a new job type or scheduler action | see `skills/change-the-scheduler/SKILL.md`, step 4 |
| a fault fixed | a test that fails without the fix and passes with it |
| something removed | the tests, expectations and README entries for it. Remove them; do not leave them skipped |

To find what already tests the area, read the view's README: `docs/views/<address>/README.md`.

### 3. Make the changes, in this order

**a. The page object** (`src/main/java/org/ikasan/testharness/pages/`). It is the only place that knows how to find the page's elements. Find elements by the id set in the dashboard:
```java
page.locator("#jobPlanUploadSaveButton").click();
```
If the element has no id, add one in the dashboard (`skills/change-the-dashboard-ui/SKILL.md`, step 2b) and list it in the README section "Selectors and dashboard ids". Do not find elements by their position or by styling.

A **new** page object must be registered before a test can take it as a parameter: add its class to `PAGE_OBJECTS` in `src/main/java/org/ikasan/testharness/junit/HarnessExtension.java`.

**b. The expectation file** (`expectations/<area>/<file>.yaml`), when the test is data-driven. Values that are data belong here, not in Java: a module, an event, a row of a grid, a user. A text of the dashboard itself that one test checks (a title, a notification) may stay in the test. The format is in the README, "Expectations".

**c. The test** (`src/test/java/org/ikasan/testharness/it/<area>/<Name>IT.java`). Add to the class that already tests the view; add a class only for a new view or area. A new class goes in the folder that matches the view's package in the dashboard (`ui/administration` is `it/admin`, `ui/scheduler` is `it/scheduler`, `ui/search` is `it/search`), and carries that area's tag, as its neighbours do. A test:
```java
/** A held job is not run when its turn comes, and runs once it is released. */
@Test
void heldJobWaitsUntilReleased(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent)
```
- Name it as a sentence saying what must be true.
- Start with a comment of one or two sentences: what it does, and what must be true.
- It creates what it needs and does not rely on another test having run.
- It waits for a state, never for a time. Use the helpers (`Vaadin.waitForVaadin`, `api.waitForJob`, the grid's `waitForText`), not `sleep`.
- It asserts something of the **content**, not only that no error was shown.
- Tag it: `@Tag("mutating")` on a class that changes data others read; `@Tag("smoke")` on the one or two tests that best show the area works.

**d. Never assert what the dashboard happens to do today without knowing it is right.** If you are not sure what should happen, **ask the person**.

### 4. Run the tests of what you touched, on both datastores

If the dashboard changed, rebuild its jar first (`skills/build-and-run/SKILL.md`, rule 4). Then:
```bash
cd ikasaneip
mvn -Pall,e2e verify -pl test-harness -Dit.test=<TheIT>
mvn -Pall,e2e verify -pl test-harness -Dit.test=<TheIT> -Dharness.env=compose-solr
```
Run the classes you changed and the other classes of the same view (its README lists them).

### 5. When a test fails, decide which is wrong

**Do not change a test only to make it pass.** First decide which of these it is. Row C also applies to a test that passes: one whose name or comment claims more than its code checks, which you may notice when you read it or rename it.

| It is | How you know | Do |
|---|---|---|
| **A. The test is out of date** | the change you made is the reason, and the new behaviour is what was asked for | Update the test and its expectation. Say what changed |
| **B. The dashboard is wrong** | the test states what should happen, and the dashboard does something else | A finding. Leave the test. Report it: the test, what was expected, what happened. Fix the dashboard only if that is your task |
| **C. The test is weak or wrong** | it passes or fails for a reason other than what it claims to check, or its name says more than it checks | Fix the test so that it checks its claim, or give it a name that says what it does. If you cannot tell which is meant, ask. Say what you did |
| **D. The run broke** | nothing ran, or everything failed the same way | `skills/build-and-run/SKILL.md`, "When the run itself fails" |
| **E. You cannot tell** | it is about what should happen, or who should have access | Stop and ask the person |

A test that fails on one datastore and passes on the other is usually B: the two are meant to behave the same.

### 6. If the change touches what customers run

Some tests also run in customer projects, on their data. They are tagged `portable` and may not name this repository's test data in Java: `PortableTestsTest` fails the build if they do.
- A change to a portable test: keep every data value in its YAML file.
- A change to an expectation **format**, to a harness command, or to the run-scenario language: update the customer's instructions too, under `customer-template/skills/`. `SkillsTest` fails the build when their examples stop being valid.
- Run the harness's own unit tests: `mvn -Pall,e2e test -pl test-harness`.

### 7. Describe the tests, then audit

Follow `skills/document-the-tests/SKILL.md`. Then:
```bash
cd ikasaneip/test-harness && mvn -q exec:java -Dexec.args="audit"
```
Clear everything it lists as out of date. For each item it lists to look at, check it and say what you found.

### 8. Report

Say: what changed in the dashboard; the tests added, changed and removed; what you ran, on which datastore, with the result lines; each failure and which of A to E it was; anything you could not run.

## Common mistakes

- **Changing the dashboard and not rebuilding the jar** before running the tests.
- **Running on MongoDB only.**
- **A test that checks only that the page did not show an error.**
- **A test that relies on what an earlier test left behind.**
- **A value of the test data written in Java** in a portable test.
- **Editing an expectation to match the dashboard** without deciding which was wrong.
- **Leaving the README of the view as it was.**
