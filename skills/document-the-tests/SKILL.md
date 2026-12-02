---
name: document-the-tests
description: Keep the per-view READMEs of the Ikasan dashboard test harness true: describe a new test, update a changed one, remove a deleted one, add a view. Use after any change to a test, an expectation file, or the set of dashboard views.
---

# Document the tests

**Use this after** adding, changing or removing a test or a scenario, and after adding or removing a view of the dashboard.

`ikasaneip/test-harness/docs/views/` has one README per dashboard view, in a folder named after the view's address, and one for each area that is not a view (`access`, `rest-api`, `ingestion`, `job-plan-runs`). `docs/views/README.md` is the index. They are written by hand: nothing generates them. Paths below are under `ikasaneip/test-harness/`.

**Read `docs/views/login/README.md` first.** It is the model: follow its headings and tone exactly.

## Steps

### 1. See what is out of date

```bash
cd ikasaneip/test-harness && mvn -q exec:java -Dexec.args="audit"
```
It lists, among other things: tests not described in any README, descriptions of tests that are gone, scenarios not listed, views with no README, wrong counts and broken links. Work through that list with the steps below.

### 2. A new test

Decide which view it is **mainly about**. A test is described in one README only. Under the heading of its test class (add the class heading if it is the class's first test there):

```markdown
#### `heldJobWaitsUntilReleased`

Clicks Hold Job on `okA`, which must be `ON_HOLD` over REST and `ON HOLD` in the grid. After `trigger` fires and completes, `okA` must still be on hold and must not have been sent to the agent. Clicking Release Job must let the instance end, with `okA` then `okB` sent to the agent.

- **Tags:** `scheduler`, `mutating`, `smoke`
- **Job plan:** `E2E-CHAIN`
- **Agent:** needs the fake scheduler agent
```

- **The heading** is the exact method name. Add ` (data-driven)` for a test that runs once per scenario of a YAML file.
- **The description** is two or three plain sentences: what the test does in the dashboard, then what must be true. Write it from the test's code, including the helper methods it calls, not from its name.
- **The facts lines**, only those that apply: **Tags** (every tag on the class and the method); **Expectations** (the YAML file); **Job plan**; **Persona** (when it logs in as someone other than admin); **Agent**; **Data**.
- **A data-driven test** lists its scenarios by their exact `name`, each with its tags in brackets.

If the test also goes through another view, add a line under that view's `## Also exercised by`, linking back.

### 3. A changed test

Read the test again and rewrite its description to match what it now does and checks. If only its name changed, change the heading, and check that the new name does not claim more than the code checks: if it does, see row C of step 5 in `skills/keep-the-test-harness-current/SKILL.md`. If what it used to leave unchecked is now checked, remove the matching line under `## Not covered`, and the other way round.

### 4. A removed test or scenario

Remove its heading and description, or its line in the scenario list. Remove links to it from other READMEs. If nothing tests that behaviour now, add a line under `## Not covered`.

### 5. A new scenario of a data-driven test

Add its name to the list under the test, in the README of the view it concerns. A scenario is listed in one README only.

### 6. A new view of the dashboard

Create `docs/views/<address>/README.md` with the same parts as the model:
1. the image line and the title;
2. the table: **Route**, **Dashboard class**, **How a user gets here**;
3. one or two sentences on what the view is for;
4. `## Tests`, with a count line and the tests, or the line "No functional tests cover this view directly.";
5. `## Also exercised by`;
6. `## Not covered`: what the view offers that no test reaches.

Add its row to the index, `docs/views/README.md`.

### 7. The counts

- In the README: the line under `## Tests`, "N test methods, M scenarios." Count the test headings in that README, and the scenarios of its data-driven tests.
- In the index: the row of the view, and the totals in the list at the top.
- In the harness `README.md`, section "Coverage": the number of views, of test methods, of test classes and of scenarios.

The audit checks all of these.

### 8. The harness README, when it applies

`README.md` has lists that tests feed:

| When | Add to |
|---|---|
| a test found a fault in the dashboard, and it was fixed | "Bugs these tests found that are now fixed": the fault, the test that shows it, the fix |
| a test showed a fault that was **not** fixed | "Scheduler bugs seen but not covered by a failing test", or "Smaller inconsistencies the tests show", with the test |
| an id was added to the dashboard for a test | "Selectors and dashboard ids" |
| a question of who should have access came up and was not decided | "Access questions seen but not decided" |
| a job plan was added for a test | the table under "Job plan fixtures" |

### 9. Audit again

Run the command of step 1. It must not list anything under the documentation headings. Report what you changed, README by README.

## Style

- Plain words and short sentences, in the present tense. British spelling.
- Code names, addresses, ids and file names in backticks.
- State what the test checks. Do not praise it, and do not describe what it does not do except under `## Not covered`.
- Do not address the reader.

## Common mistakes

- **Describing a test from its name.** Names drift from the code; several did in this project.
- **Describing one test in two READMEs.** Describe it once and link.
- **Forgetting the count line and the index.**
- **Leaving a `## Not covered` line that a new test has made untrue.**
- **A scenario renamed in the YAML and not in the README.**
