![IKASAN](./ikasaneip/developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Ikasan Visualisation Dashboard

Unit tests are written with the assistance of (Karibu)(https://github.com/mvysny/karibu-testing/tree/master/karibu-testing-v10). This framework 
allows UI components to be tested without the need for browser of and related drivers.

For documentation on using Vaadin Flow and Spring, visit [vaadin.com/docs](https://vaadin.com/docs/v10/flow/spring/tutorial-spring-basic.html)

For more information on Vaadin Flow, visit https://vaadin.com/flow.


## End-to-end tests

The dashboard is tested in a browser, against a real datastore, by the test harness in [`ikasaneip/test-harness`](ikasaneip/test-harness/README.md). What is tested is described view by view in [`ikasaneip/test-harness/docs/views`](ikasaneip/test-harness/docs/views/README.md).

In CI they run on GitHub Actions (`.github/workflows/end-to-end.yml`) for each pull request to a maintained branch and each release tag, once on MongoDB and once on Solr. `.github/workflows/build-and-deploy.yml` builds and runs the unit tests on every push and pull request, deploys snapshots to OSS from the maintained branches and signed releases from tags.

## Working with an AI agent

[`AGENTS.md`](AGENTS.md) tells an AI coding agent how to work on this repository, and [`skills/`](skills) holds the procedures it follows: building and running, changing the user interface, persistence, the REST api and the scheduler, and then bringing the end-to-end tests and their documentation in line. They are plain Markdown and name no vendor or tool, so any agent that can read files and run commands can follow them. Tell the agent to read `AGENTS.md`.

A change to the dashboard is not finished until its tests and their descriptions are. The harness command `audit` lists what is out of date (see the harness README).
