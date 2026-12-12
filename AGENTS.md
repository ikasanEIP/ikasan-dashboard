# Instructions for AI agents

This repository is the **Ikasan Dashboard**: a web application (Java, Spring Boot, Vaadin) that shows what Ikasan integration modules are doing and runs the Ikasan scheduler. It stores its data in **MongoDB or Solr**; both are supported and must behave the same. The Maven build is under `ikasaneip/`.

It has an end-to-end **test harness** (`ikasaneip/test-harness/`) that drives the real dashboard in a browser, and a README for each view saying what is tested (`ikasaneip/test-harness/docs/views/`).

You need two abilities only: reading and writing files, and running a shell command. The `skills/` folder holds the procedures. Each is plain Markdown with numbered steps. Read the skill for the work in hand, then follow its steps in order.

## Which skill to read

| The work | Read |
|---|---|
| Building, running the dashboard or the tests, or a build that fails | `skills/build-and-run/SKILL.md` |
| A view, dialog, grid, menu item or text of the dashboard | `skills/change-the-dashboard-ui/SKILL.md` |
| How data is stored or searched (MongoDB, Solr), or a REST endpoint | `skills/change-persistence-or-rest/SKILL.md` |
| Job plans, job plan instances, scheduler agents | `skills/change-the-scheduler/SKILL.md` |
| **After any change above:** bringing the tests in line | `skills/keep-the-test-harness-current/SKILL.md` |
| **After any change to a test:** bringing its description in line | `skills/document-the-tests/SKILL.md` |
| Finding where something is | `skills/reference/project-map.md` |
| The module designer (work done in phases: read its plan and progress before continuing it) | `ikasaneip/developer/docs/module-designer/plan.md` |

## Rules that always apply

1. **A change to the dashboard is not finished until its tests and their descriptions are.** After the change, follow `keep-the-test-harness-current`, then `document-the-tests`.
2. **Never weaken a test to make it pass.** When a test fails, first decide which is wrong, the test or the dashboard. If the dashboard is wrong, that is a finding: report it, and fix the dashboard only if asked to.
3. **Every view with a route checks the user's authorities on entry.** A view that is open to everyone on purpose says so in a comment. A deep link that shows data needs the same check as the screen that normally shows it.
4. **MongoDB and Solr behave the same.** A change to how one stores or finds data needs the same change for the other, and a test of each.
5. **Run the audit before saying the work is finished:**
   ```bash
   cd ikasaneip/test-harness && mvn -q exec:java -Dexec.args="audit"
   ```
   It prints two lists.
   - **OUT OF DATE:** clear everything your work caused. For an item that was there before your work, fix it if it is documentation or a missing translation, and report anything else.
   - **TO LOOK AT:** check each item and say in your report what you found. Some need a decision only the person can make, and stay on the list until they decide.
6. **Say what you ran and what you did not.** A test you did not run is not a test that passed.
7. **Do not commit, push, or change files outside this repository** unless the person asks. Do not put passwords or keys in any file.
8. **Ask the person when the code cannot tell you**: what a feature should do, who should be allowed to see something, whether a behaviour is a fault. **If you cannot ask, do not guess.** Leave that one thing undone, do everything that does not depend on it, and put the question at the top of your report with what waits on the answer.
