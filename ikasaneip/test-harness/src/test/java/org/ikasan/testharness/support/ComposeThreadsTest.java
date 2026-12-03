package org.ikasan.testharness.support;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Compose#threadDumpOf and #threadsIn: the last thread dump in a container's log, and the threads in given code. */
class ComposeThreadsTest
{
    private static final String P = "dashboard-mongo-1  | ";

    @Test
    void keepsOnlyThreadsInIkasanCodeFromTheLastDump()
    {
        String log = String.join("\n",
            P + "Full thread dump OpenJDK (an older dump)",
            P + "\"old-thread\" #1 waiting",
            P + "\tat org.ikasan.Old.run(Old.java:1)",
            P,
            P + "2026-12-02 INFO an ordinary log line",
            P + "Full thread dump OpenJDK 64-Bit Server VM",
            P,
            P + "\"http-nio-9090-exec-1\" #74 daemon waiting on condition",
            P + "   java.lang.Thread.State: WAITING (parking)",
            P + "\tat jdk.internal.misc.Unsafe.park(Native Method)",
            P,
            P + "\"ContextImportFileDialog-0\" #120 daemon runnable",
            P + "   java.lang.Thread.State: RUNNABLE",
            P + "\tat java.net.SocketInputStream.read(SocketInputStream.java:1)",
            P + "\tat org.ikasan.job.orchestration.provision.job.JobProvisionServiceImpl.provisionJobs(JobProvisionServiceImpl.java:120)",
            P,
            P + "JNI global refs: 30, weak refs: 0",
            P + "\"not-a-thread-after-the-dump\" at org.ikasan.Late");

        String dump = Compose.threadDumpOf(log);
        String threads = Compose.threadsIn(dump, "org.ikasan");

        assertThat(dump).contains("http-nio-9090-exec-1", "ContextImportFileDialog-0")
            .doesNotContain("old-thread", "not-a-thread", "dashboard-mongo-1", "JNI global refs");

        assertThat(threads)
            .startsWith("\"ContextImportFileDialog-0\"")
            .contains("JobProvisionServiceImpl.provisionJobs", "SocketInputStream.read")
            .doesNotContain("http-nio", "old-thread", "not-a-thread", "dashboard-mongo-1");
    }

    @Test
    void saysSoWhenThereIsNoDumpOrNoSuchThread()
    {
        assertThat(Compose.threadsIn(Compose.threadDumpOf("just a log line"), "org.ikasan"))
            .isEqualTo("(no thread dump in the log)");
        assertThat(Compose.threadsIn(Compose.threadDumpOf("Full thread dump\n\n\"idle\" #1\n\tat jdk.Foo.bar\n"),
            "org.ikasan", "com.vaadin")).isEqualTo("(no thread in org.ikasan, com.vaadin code)");
    }
}
