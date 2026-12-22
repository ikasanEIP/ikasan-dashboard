package org.ikasan.testharness.scheduler;

import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.support.Scenario;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Reading job plan bundles and the run scenarios written for them. Nothing is started. */
class PlanRunTest
{
    private static Scenario scenario(Map<String, Object> input, Map<String, Object> expect)
    {
        return new Scenario("a run", List.of(), null, List.of(), input, expect);
    }

    @Test
    void aFolderBundleGivesEachJobItsAgentTypeAndChildPlans()
    {
        PlanBundle bundle = PlanBundle.read("E2E-AGENTS");

        assertThat(bundle.agents()).containsExactly("scheduler-agent", "second-agent");
        assertThat(bundle.job("okB").job().identifier()).isEqualTo("second-agent-okB");
        assertThat(bundle.job("okB").child()).isEqualTo("E2E-AGENTS-1");
        assertThat(bundle.job("trigger").job().agentFired()).isTrue();
        assertThat(bundle.job("okA").job().type()).isEqualTo(PlanBundle.COMMAND);
        assertThat(bundle.jobNames("scheduler-agent")).containsExactly("okA", "trigger");
    }

    /**
     * A plan is a folder (the template's DAILY-ORDERS) or a zip exported from a dashboard, whose entries are under the
     * plan's own directory: the zip of the folder, made as an export is, reads the same.
     */
    @Test
    void anExportedZipReadsTheSameAsTheFolder(@org.junit.jupiter.api.io.TempDir Path dir) throws Exception
    {
        Path folder = ConfigLoader.harnessRoot().resolve("customer-template/data/jobplans/DAILY-ORDERS");
        Path zip = dir.resolve("DAILY-ORDERS.zip");
        try (java.util.zip.ZipOutputStream out = new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(zip));
             java.util.stream.Stream<Path> files = java.nio.file.Files.walk(folder))
        {
            for (Path file : files.filter(java.nio.file.Files::isRegularFile).sorted().toList())
            {
                out.putNextEntry(new java.util.zip.ZipEntry("DAILY-ORDERS/" + folder.relativize(file).toString().replace('\\', '/')));
                java.nio.file.Files.copy(file, out);
                out.closeEntry();
            }
        }

        PlanBundle fromFolder = PlanBundle.ofFolder("DAILY-ORDERS", folder);
        PlanBundle fromZip = PlanBundle.ofZip("DAILY-ORDERS", zip);

        assertThat(fromFolder.agents()).containsExactly("orders-agent");
        assertThat(fromFolder.jobs()).extracting(PlanBundle.Job::name).containsExactlyInAnyOrder("startOfDay", "loadOrders", "publishOrders");
        assertThat(fromFolder.job("DAILY-ORDERS-1/loadOrders").toString()).isEqualTo("DAILY-ORDERS-1/loadOrders");
        assertThat(fromZip.jobs()).isEqualTo(fromFolder.jobs());
    }

    /**
     * The agents a plan names are renamed as the run says (scheduler.agents): each job's agent and identifier change
     * in one pass, so two agents can even swap names, and the job names inside them stay.
     */
    @Test
    void aBundleIsRewrittenOntoTheAgentsTheRunNames() throws Exception
    {
        java.util.function.UnaryOperator<String> swap = a -> switch (a)
        {
            case "scheduler-agent" -> "second-agent";
            case "second-agent" -> "scheduler-agent";
            default -> a;
        };
        PlanBundle rewritten = PlanBundle.ofZip("E2E-AGENTS", JobPlans.zip("E2E-AGENTS", swap));

        PlanBundle original = PlanBundle.read("E2E-AGENTS");
        assertThat(rewritten.job("okA").job().identifier()).isEqualTo("second-agent-okA");
        assertThat(rewritten.job("okB").job().identifier()).isEqualTo("scheduler-agent-okB");
        assertThat(rewritten.jobs()).isEqualTo(original.onAgents(swap).jobs());

        PlanBundle renamed = PlanBundle.ofZip("E2E-AGENTS",
            JobPlans.zip("E2E-AGENTS", a -> a.equals("scheduler-agent") ? "orders-agent" : a));
        assertThat(renamed.agents()).containsExactly("orders-agent", "second-agent");
        assertThat(renamed.job("okA").job().identifier()).isEqualTo("orders-agent-okA");
        assertThat(JobPlans.zip("E2E-CHAIN", (java.util.function.UnaryOperator<String>) a -> a))
            .as("nothing renamed").isEqualTo(JobPlans.zip("E2E-CHAIN"));
    }

    /** A JSON string with escaped quotes (a command line) does not throw the renaming out of step. */
    @Test
    void escapedQuotesDoNotUpsetTheRenaming()
    {
        PlanBundle bundle = PlanBundle.read("E2E-AGENTS");
        String json = "{ \"commandLine\": \"echo \\\"a\\\" \\\"b\\\"\", \"agentName\": \"scheduler-agent\","
            + " \"identifier\": \"scheduler-agent-okA\", \"note\": \"scheduler-agent\" }";

        String renamed = JobPlans.onAgents(json, bundle, a -> a.equals("scheduler-agent") ? "orders-agent" : a);

        assertThat(renamed).isEqualTo("{ \"commandLine\": \"echo \\\"a\\\" \\\"b\\\"\", \"agentName\": \"orders-agent\","
            + " \"identifier\": \"orders-agent-okA\", \"note\": \"scheduler-agent\" }");
    }

    /**
     * An exported plan keeps its diagram as one JSON string (userGeneratedLayout) of 700,000 characters and tens of
     * thousands of escapes. The renaming reads it without overflowing a 1 MB thread stack: a regex that repeats once
     * per character did.
     */
    @Test
    void aVeryLongStringDoesNotOverflowTheStack() throws Exception
    {
        PlanBundle bundle = PlanBundle.read("E2E-AGENTS");
        StringBuilder layout = new StringBuilder();
        while (layout.length() < 720_000)
        {
            layout.append("{\\\"x\\\":12,\\\"label\\\":\\\"scheduler-agent\\\"},");
        }
        String json = "{ \"userGeneratedLayout\": \"" + layout + "\", \"agentName\": \"scheduler-agent\","
            + " \"identifier\": \"scheduler-agent-okA\" }";

        String[] renamed = new String[1];
        Throwable[] failed = new Throwable[1];
        Thread thread = new Thread(null, () -> {
            try
            {
                renamed[0] = JobPlans.onAgents(json, bundle, a -> a.equals("scheduler-agent") ? "orders-agent" : a);
            }
            catch (Throwable t)
            {
                failed[0] = t;
            }
        }, "small-stack", 1024 * 1024);
        thread.start();
        thread.join();

        assertThat(failed[0]).as("renaming a 720,000 character string on a 1 MB stack").isNull();
        assertThat(renamed[0]).isEqualTo("{ \"userGeneratedLayout\": \"" + layout + "\", \"agentName\": \"orders-agent\","
            + " \"identifier\": \"orders-agent-okA\" }");
    }

    /** A real agent run: the stack has one agent, so a plan on two is uploaded with every job on that one. */
    @Test
    void aBundleIsRewrittenOntoOneAgent() throws Exception
    {
        Path zip = JobPlans.zip("E2E-AGENTS", "scheduler-agent");

        PlanBundle rewritten = PlanBundle.ofZip("E2E-AGENTS", zip);
        assertThat(rewritten.agents()).containsExactly("scheduler-agent");
        assertThat(rewritten.job("okB").job().identifier()).isEqualTo("scheduler-agent-okB");
        assertThat(rewritten.jobs()).isEqualTo(PlanBundle.read("E2E-AGENTS").onAgent("scheduler-agent").jobs());
        String context = new String(PlanBundle.files("E2E-AGENTS").get("context/E2E-AGENTS.json"));
        assertThat(JobPlans.onAgent(context, PlanBundle.read("E2E-AGENTS"), "scheduler-agent"))
            .doesNotContain("second-agent").contains("\"scheduler-agent-okB\"");
        assertThat(JobPlans.zip("E2E-CHAIN", "scheduler-agent")).as("already on that agent").isEqualTo(JobPlans.zip("E2E-CHAIN"));
        try (java.util.zip.ZipFile file = new java.util.zip.ZipFile(zip.toFile()))
        {
            assertThat(file.entries().nextElement().getName()).as("the first entry").isEqualTo("E2E-AGENTS/");
        }
    }

    @Test
    void aJobThatIsNotInThePlanIsNamedWithThePlansJobs()
    {
        assertThatThrownBy(() -> PlanBundle.read("E2E-CHAIN").job("nope"))
            .hasMessageContaining("plan E2E-CHAIN has no job 'nope'").hasMessageContaining("E2E-CHAIN-1/okA");
    }

    @Test
    void aScenarioIsReadIntoStepsAndExpectations()
    {
        PlanRun run = PlanRun.parse(scenario(
            Map.of("plan", "E2E-CHAIN", "parameters", Map.of("DAY", 1), "outcomes", Map.of("okA", Map.of("fail", 2), "okB", "running"),
                "steps", List.of(Map.of("fire", "trigger"), Map.of("expect", Map.of("jobs", Map.of("okA", "ERROR"), "notRun", List.of("okB"))),
                    Map.of("reset", "okA"), Map.of("outcome", Map.of("okA", "succeed")), Map.of("submit", "E2E-CHAIN-1/okA"),
                    Map.of("complete", "okB"), Map.of("holdAll", true), Map.of("globalEvent", "go"))),
            Map.of("instance", "ENDED", "otherJobs", "COMPLETE", "jobs", Map.of("okA", "ON HOLD"),
                "before", List.of(List.of("okA", "okB")), "sent", Map.of("okA", Map.of("parameters", Map.of("DAY", 1))))),
            PlanBundle.read("E2E-CHAIN"));

        assertThat(run.problems()).isEmpty();
        assertThat(run.plan()).isEqualTo("E2E-CHAIN");
        assertThat(run.parameters()).containsEntry("DAY", "1");
        assertThat(run.scriptsOutcomes()).isTrue();
    }

    @Test
    void aScenarioWithoutOutcomesCanRunOnARealAgent()
    {
        PlanRun run = PlanRun.parse(scenario(Map.of("plan", "E2E-CHAIN", "steps", List.of(Map.of("fire", "trigger"))),
            Map.of("instance", "ENDED")), PlanBundle.read("E2E-CHAIN"));

        assertThat(run.problems()).isEmpty();
        assertThat(run.scriptsOutcomes()).isFalse();
    }

    @Test
    void everyMistakeIsReportedWithWhereItIs()
    {
        PlanRun run = PlanRun.parse(scenario(
            Map.of("plan", "E2E-CHAIN", "outcome", Map.of(), "outcomes", Map.of("trigger", "succeed", "okA", "explode", "okB", Map.of("fail", "x")),
                "steps", List.of(Map.of("fire", "okA"), Map.of("launch", "okA"), Map.of("hold", "missing"), "fire trigger",
                    Map.of("expect", Map.of("jobs", Map.of("okA", "done"), "status", "x")))),
            Map.of("before", List.of(List.of("okA"), List.of("trigger", "okA")), "sent", Map.of("okA", Map.of()), "notRun", List.of("ghost"))),
            PlanBundle.read("E2E-CHAIN"));

        assertThat(String.join("\n", run.problems()))
            .contains("input.outcome is not known")
            .contains("E2E-CHAIN-1/trigger is not a command job")
            .contains("outcome of okA is 'explode'")
            .contains("'x' is not a return code")
            .contains("step 1 (fire): E2E-CHAIN-1/okA is not a job the agent fires")
            .contains("step 2 (launch) is not a step")
            .contains("step 3 (hold): plan E2E-CHAIN has no job 'missing'")
            .contains("step 4 must be one action")
            .contains("'done' is not a status")
            .contains("step 5 (expect).status is not known")
            .contains("expect.before: each entry is a list of two or more jobs")
            .contains("expect.before: E2E-CHAIN-1/trigger is not a command job, so it is never sent to the agent")
            .contains("expect.sent.okA needs parameters")
            .contains("expect.notRun: plan E2E-CHAIN has no job 'ghost'");
        assertThatThrownBy(() -> run.execute("id", null, null, null)).isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("scenario 'a run'");
    }

    /**
     * On a real agent (no fake agent), fire and submit steps submit the job by hand: with scheduler.submitVia rest
     * over the agent's REST endpoints (SchedulerApi#submitJob, from the job's own child plan), with ui by clicking
     * Submit Job on the instance's page.
     */
    @Test
    void onARealAgentJobsAreSubmittedAsSubmitViaSays()
    {
        PlanRun run = PlanRun.parse(scenario(Map.of("plan", "E2E-CHAIN", "steps", List.of(Map.of("fire", "trigger"),
            Map.of("submit", "E2E-CHAIN-1/okA"))), Map.of("jobs", Map.of("okA", "COMPLETE"))), PlanBundle.read("E2E-CHAIN"));
        List<String> rest = new java.util.ArrayList<>();
        List<String> clicked = new java.util.ArrayList<>();
        SchedulerApi api = new SchedulerApi(null)
        {
            @Override
            public void submitJob(String contextInstanceId, String childContextName, String jobIdentifier, String type)
            {
                rest.add(contextInstanceId + " " + childContextName + "/" + jobIdentifier + " " + type);
            }

            @Override
            public java.util.Optional<String> jobStatus(String contextInstanceId, String childContextName, String jobIdentifier)
            {
                return java.util.Optional.of("COMPLETE");
            }
        };
        PlanRun.Ui ui = new PlanRun.Ui()
        {
            @Override
            public void submit(PlanBundle.JobRef job)
            {
                clicked.add(job.toString());
            }

            @Override
            public Map<String, String> statuses()
            {
                return Map.of();
            }
        };

        run.execute("id-1", api, null, ui, new PlanRun.Settings(java.time.Duration.ofSeconds(1), true));
        assertThat(rest).containsExactly("id-1 E2E-CHAIN-1/scheduler-agent-trigger quartz",
            "id-1 E2E-CHAIN-1/scheduler-agent-okA internal");
        assertThat(clicked).isEmpty();

        rest.clear();
        run.execute("id-2", api, null, ui, new PlanRun.Settings(java.time.Duration.ofSeconds(1), false));
        assertThat(rest).isEmpty();
        assertThat(clicked).containsExactly("E2E-CHAIN-1/trigger", "E2E-CHAIN-1/okA");
    }

    /** A plan run waits run.planRunTimeoutSeconds, as configured: timeoutScale does not multiply it. */
    @Test
    void thePlanRunTimeoutIsNotScaled()
    {
        org.ikasan.testharness.config.HarnessConfig defaults = ConfigLoader.load(Map.of("HARNESS_RUN_TIMEOUT_SCALE", "3"),
            new java.util.Properties());
        assertThat(PlanRun.Settings.of(defaults).timeout()).isEqualTo(java.time.Duration.ofSeconds(180));
        assertThat(PlanRun.Settings.of(defaults).submitViaRest()).as("submitVia rest by default").isTrue();

        org.ikasan.testharness.config.HarnessConfig set = ConfigLoader.load(Map.of("HARNESS_RUN_TIMEOUT_SCALE", "3",
            "HARNESS_RUN_PLAN_RUN_TIMEOUT_SECONDS", "45", "HARNESS_SCHEDULER_SUBMIT_VIA", "ui"), new java.util.Properties());
        assertThat(PlanRun.Settings.of(set).timeout()).isEqualTo(java.time.Duration.ofSeconds(45));
        assertThat(PlanRun.Settings.of(set).submitViaRest()).isFalse();
    }
}
