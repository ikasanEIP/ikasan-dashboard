package org.ikasan.testharness.it.scheduler;

import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.pages.scheduler.JobPlansPage;
import org.ikasan.testharness.scheduler.SchedulerApi;
import org.ikasan.testharness.support.DashboardApi;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A job plan's email notification settings (E2E-NOTIFY: who is told about the plan, and about okA's errors). The
 * dashboard has no screen for them: they arrive with the plan's bundle, are read back over REST, leave with its
 * export, and are deleted with the plan. Sending mail is not covered (the harness runs no mail server).
 */
@HarnessTest
@Tag("scheduler")
@Tag("mutating")
class EmailNotificationIT
{
    private static final String PLAN = "E2E-NOTIFY";

    /** The response body, whatever the status: nothing found may be an empty result or an error status. */
    private static String read(DashboardApi api, String path)
    {
        var response = api.call("GET", path, null);
        return response.statusCode() + " " + response.body();
    }

    private static String plan(DashboardApi api)
    {
        return read(api, "/rest/emailNotificationContext/get/" + PLAN + "/10/0");
    }

    private static String jobs(DashboardApi api)
    {
        return read(api, "/rest/emailNotificationDetails/get/" + PLAN + "/10/0");
    }

    private static List<String> entries(Path zip) throws IOException
    {
        List<String> names = new ArrayList<>();
        try (ZipInputStream in = new ZipInputStream(java.nio.file.Files.newInputStream(zip)))
        {
            for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry())
            {
                names.add(e.getName());
            }
        }
        return names;
    }

    @Test
    void notificationSettingsArriveWithThePlanLeaveWithItsExportAndGoWithIt(JobPlansPage jobPlans, SchedulerApi api)
        throws IOException
    {
        DashboardApi dashboard = api.dashboard();
        if (api.planExists(PLAN))
        {
            jobPlans.open().delete(PLAN);
        }
        jobPlans.open().upload(PLAN);

        assertThat(plan(dashboard)).as("the plan's notification settings")
            .contains(PLAN, "ops@harness.invalid", "oncall@harness.invalid", "ERROR", "COMPLETE");
        assertThat(jobs(dashboard)).as("okA's notification settings")
            .contains("okA", PLAN + "-1", "ERROR", "okA-owner@harness.invalid", "okA failed");

        Path bundle = jobPlans.open().export(PLAN, false, "Download Job Plan Bundle").path();
        assertThat(entries(bundle)).as("entries of the exported bundle")
            .anyMatch(e -> e.contains("/notification/") && e.endsWith(".json"))
            .anyMatch(e -> e.contains("/notification_details/") && e.endsWith(".json"));

        jobPlans.open().delete(PLAN);
        assertThat(plan(dashboard)).as("notification settings once the plan is deleted").doesNotContain("ops@harness.invalid");
        assertThat(jobs(dashboard)).as("job notification settings once the plan is deleted")
            .doesNotContain("okA-owner@harness.invalid");
    }
}
