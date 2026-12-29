package org.ikasan.job.orchestration.core.machine;

import org.ikasan.job.orchestration.context.cache.ContextMachineCache;
import org.ikasan.job.orchestration.context.cache.JobLockCacheImpl;
import org.ikasan.job.orchestration.context.validation.ContextTemplateValidator;
import org.ikasan.job.orchestration.core.AbstractTest;
import org.ikasan.job.orchestration.core.ScheduledContextInstanceServiceTestImpl;
import org.ikasan.job.orchestration.model.event.ContextualisedScheduledProcessEventImpl;
import org.ikasan.job.orchestration.model.instance.InternalEventDrivenJobInstanceImpl;
import org.ikasan.job.orchestration.service.ContextService;
import org.ikasan.job.orchestration.util.ContextHelper;
import org.ikasan.spec.metadata.service.ModuleMetaDataService;
import org.ikasan.spec.scheduled.context.model.ContextTemplate;
import org.ikasan.spec.scheduled.context.service.ScheduledContextService;
import org.ikasan.spec.scheduled.event.model.ContextInstanceStateChangeEvent;
import org.ikasan.spec.scheduled.instance.model.ContextInstance;
import org.ikasan.spec.scheduled.instance.model.InstanceStatus;
import org.ikasan.spec.scheduled.instance.model.SchedulerJobInstance;
import org.ikasan.spec.scheduled.instance.model.SchedulerJobInstanceRecord;
import org.ikasan.spec.scheduled.instance.service.ContextInstancePublicationService;
import org.ikasan.spec.scheduled.instance.service.SchedulerJobInstanceService;
import org.ikasan.spec.scheduled.job.service.JobUtilsService;
import org.ikasan.spec.scheduled.joblock.service.JobLockCacheInitialisationService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import static org.ikasan.job.orchestration.core.machine.ContextMachineTestHelper.createInternalJobsMap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A PREPARED job plan instance is one created ahead of its start time. Its status must stay PREPARED until the
 * scheduler starts it, whatever an operator does to its jobs beforehand.
 *
 * <p>These tests use /data/context.json:
 * <pre>
 * Context1 (root, no jobs)
 *   Context2 (no jobs)
 *     Context3  jobName1..6  (jobName5 waits on 1 and 2, or 3; jobName6 waits on 4 and 5)
 *     Context4  jobName7..11 (jobName9 waits on 7 or 8; ...)
 *   Context5  jobName12..16  (jobName14 waits on 12 and 13; jobName16 waits on 14 and 15)
 * </pre>
 *
 * Skipping a job that waits on others makes the machine work out which jobs could run next. That walks the nested
 * contexts and re-evaluates the root after each of its children. Before the fix, this moved a PREPARED root to
 * WAITING. Context5 shows it, because it is the root's second child: the root is re-evaluated after Context2. When
 * the job's context is reached, its preceding job is WAITING, not ERROR, so the walk throws there, and the machine
 * ignores the exception. A job under the root's first child, Context2, is reached before the root is re-evaluated,
 * so those skips never moved it.
 *
 * <p>Disabling or reinstating a job set the root to WAITING outright before re-evaluating it. They now do that
 * only when the instance is not PREPARED.
 */
@RunWith(MockitoJUnitRunner.class)
public class ContextMachinePreparedStatusTest extends AbstractTest {

    private static final String CONTEXT_FILE = "/data/context.json";

    private final ContextService contextService = new ContextService();
    private final ContextTemplateValidator contextTemplateValidator = new ContextTemplateValidator();

    @Mock
    private ScheduledContextService scheduledContextService;

    @Mock
    private SchedulerJobInstanceService schedulerJobInstanceService;

    @Mock
    private JobLockCacheInitialisationService jobLockCacheInitialisationService;

    @Mock
    private ContextInstancePublicationService<ContextInstance> contextInstancePublicationService;

    @Mock
    private SchedulerJobInstanceRecord schedulerJobInstanceRecord;

    @Mock
    private ModuleMetaDataService moduleMetadataService;

    @Mock
    private JobUtilsService jobUtilsService;

    private final List<ContextInstanceStateChangeEvent> stateChangeEvents = new CopyOnWriteArrayList<>();

    @Before
    public void setUp() {
        // Skip, hold, release, disable and reinstate read the job's stored record and save it back.
        lenient().when(this.schedulerJobInstanceService.findByContextIdJobNameChildContextName(any(), any(), any()))
            .thenReturn(this.schedulerJobInstanceRecord);
        lenient().when(this.schedulerJobInstanceRecord.getSchedulerJobInstance())
            .thenAnswer(invocation -> new InternalEventDrivenJobInstanceImpl());
    }

    @After
    public void tearDown() {
        JobLockCacheImpl.instance().reset();
        ContextMachineCache.instance().resetAllCache();
    }

    // ---------------------------------------------------------------------------------------------
    // Skipping a single job
    // ---------------------------------------------------------------------------------------------

    @Test
    public void skip_job_with_preceding_jobs_in_second_child_context_keeps_root_prepared() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);

        contextMachine.skipJob("agentName14-jobName14", "Context5", true);

        assertSkipped(this.job(contextMachine, "Context5", "jobName14"));
        assertEquals(InstanceStatus.PREPARED, contextMachine.getContext().getStatus());
    }

    @Test
    public void skip_job_with_preceding_jobs_in_second_child_context_leaves_child_contexts_waiting() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);

        contextMachine.skipJob("agentName14-jobName14", "Context5", true);

        // The guard is on the PREPARED instance only: the nested contexts are still evaluated.
        assertEquals(InstanceStatus.WAITING, contextMachine.getContextStatus("Context2"));
        assertEquals(InstanceStatus.WAITING, contextMachine.getContextStatus("Context3"));
        assertEquals(InstanceStatus.WAITING, contextMachine.getContextStatus("Context4"));
        assertEquals(InstanceStatus.WAITING, contextMachine.getContextStatus("Context5"));
    }

    @Test
    public void skip_job_with_preceding_jobs_under_first_child_context_keeps_root_prepared() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);

        contextMachine.skipJob("agentName5-jobName5", "Context3", true);
        contextMachine.skipJob("agentName9-jobName9", "Context4", true);

        assertSkipped(this.job(contextMachine, "Context3", "jobName5"));
        assertSkipped(this.job(contextMachine, "Context4", "jobName9"));
        assertEquals(InstanceStatus.PREPARED, contextMachine.getContext().getStatus());
    }

    @Test
    public void skip_job_without_preceding_jobs_keeps_root_prepared() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);

        contextMachine.skipJob("agentName12-jobName12", "Context5", true);

        assertEquals(InstanceStatus.SKIPPED_COMPLETE, this.job(contextMachine, "Context5", "jobName12").getStatus());
        assertEquals(InstanceStatus.PREPARED, contextMachine.getContext().getStatus());
    }

    @Test
    public void skip_then_unskip_job_keeps_root_prepared_and_returns_job_to_waiting() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);

        contextMachine.skipJob("agentName14-jobName14", "Context5", true);
        contextMachine.skipJob("agentName14-jobName14", "Context5", false);

        SchedulerJobInstance job14 = this.job(contextMachine, "Context5", "jobName14");
        assertEquals(InstanceStatus.WAITING, job14.getStatus());
        assertEquals(false, job14.isSkip());
        assertEquals(InstanceStatus.PREPARED, contextMachine.getContext().getStatus());
    }

    @Test
    public void skip_chain_of_dependent_jobs_keeps_root_prepared() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);

        // Each skip after the first has a skipped job before it.
        contextMachine.skipJob("agentName12-jobName12", "Context5", true);
        contextMachine.skipJob("agentName13-jobName13", "Context5", true);
        contextMachine.skipJob("agentName14-jobName14", "Context5", true);
        contextMachine.skipJob("agentName15-jobName15", "Context5", true);
        contextMachine.skipJob("agentName16-jobName16", "Context5", true);

        this.job(contextMachine, "Context5").forEach(ContextMachinePreparedStatusTest::assertSkipped);
        assertEquals(InstanceStatus.PREPARED, contextMachine.getContext().getStatus());
    }

    // ---------------------------------------------------------------------------------------------
    // Skipping every job of a nested context
    // ---------------------------------------------------------------------------------------------

    @Test
    public void skip_all_jobs_of_second_child_context_keeps_root_prepared() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);

        contextMachine.skipJobs("Context5", true);

        this.job(contextMachine, "Context5").forEach(ContextMachinePreparedStatusTest::assertSkipped);
        assertEquals(InstanceStatus.PREPARED, contextMachine.getContext().getStatus());
    }

    @Test
    public void skip_all_jobs_of_every_nested_context_keeps_root_prepared() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);

        contextMachine.skipJobs("Context2", true);
        contextMachine.skipJobs("Context5", true);

        this.job(contextMachine, "Context3").forEach(ContextMachinePreparedStatusTest::assertSkipped);
        this.job(contextMachine, "Context4").forEach(ContextMachinePreparedStatusTest::assertSkipped);
        this.job(contextMachine, "Context5").forEach(ContextMachinePreparedStatusTest::assertSkipped);
        assertEquals(InstanceStatus.PREPARED, contextMachine.getContext().getStatus());
    }

    @Test
    public void skip_then_unskip_all_jobs_of_second_child_context_keeps_root_prepared() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);

        contextMachine.skipJobs("Context5", true);
        contextMachine.skipJobs("Context5", false);

        this.job(contextMachine, "Context5").forEach(job -> assertEquals(job.getJobName(), InstanceStatus.WAITING, job.getStatus()));
        assertEquals(InstanceStatus.PREPARED, contextMachine.getContext().getStatus());
    }

    // ---------------------------------------------------------------------------------------------
    // Hold and release
    // ---------------------------------------------------------------------------------------------

    @Test
    public void hold_and_release_job_in_second_child_context_keeps_root_prepared() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);

        contextMachine.holdJob("agentName14-jobName14", "Context5");
        assertTrue(this.job(contextMachine, "Context5", "jobName14").isHeld());
        assertEquals(InstanceStatus.PREPARED, contextMachine.getContext().getStatus());

        contextMachine.releaseJob("agentName14-jobName14", "Context5");
        assertEquals(false, this.job(contextMachine, "Context5", "jobName14").isHeld());
        assertEquals(InstanceStatus.PREPARED, contextMachine.getContext().getStatus());
    }

    // ---------------------------------------------------------------------------------------------
    // Disable and reinstate
    // ---------------------------------------------------------------------------------------------

    @Test
    public void disable_job_in_second_child_context_keeps_root_prepared() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);

        contextMachine.disableJob("agentName14-jobName14", "Context5");

        SchedulerJobInstance job14 = this.job(contextMachine, "Context5", "jobName14");
        assertEquals(InstanceStatus.DISABLED, job14.getStatus());
        assertTrue(job14.isDisabled());
        assertEquals(InstanceStatus.PREPARED, contextMachine.getContext().getStatus());
    }

    @Test
    public void disable_job_under_first_child_context_keeps_root_prepared() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);

        contextMachine.disableJob("agentName5-jobName5", "Context3");

        assertEquals(InstanceStatus.DISABLED, this.job(contextMachine, "Context3", "jobName5").getStatus());
        assertEquals(InstanceStatus.PREPARED, contextMachine.getContext().getStatus());
    }

    @Test
    public void disable_job_on_prepared_instance_still_evaluates_child_contexts() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);

        contextMachine.disableJob("agentName14-jobName14", "Context5");

        assertEquals(InstanceStatus.WAITING, contextMachine.getContextStatus("Context2"));
        assertEquals(InstanceStatus.WAITING, contextMachine.getContextStatus("Context3"));
        assertEquals(InstanceStatus.WAITING, contextMachine.getContextStatus("Context4"));
        assertEquals(InstanceStatus.WAITING, contextMachine.getContextStatus("Context5"));
    }

    @Test
    public void disable_then_reinstate_job_keeps_root_prepared_and_returns_job_to_waiting() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);

        contextMachine.disableJob("agentName14-jobName14", "Context5");
        contextMachine.reinstateDisabledJob("agentName14-jobName14", "Context5");

        SchedulerJobInstance job14 = this.job(contextMachine, "Context5", "jobName14");
        assertEquals(InstanceStatus.WAITING, job14.getStatus());
        assertEquals(false, job14.isDisabled());
        assertEquals(InstanceStatus.PREPARED, contextMachine.getContext().getStatus());
    }

    @Test
    public void reinstate_all_disabled_jobs_of_child_context_keeps_root_prepared() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);
        contextMachine.disableJob("agentName12-jobName12", "Context5");
        contextMachine.disableJob("agentName14-jobName14", "Context5");

        // The service finds the disabled jobs of the child context.
        SchedulerJobInstanceRecord record12 = mock(SchedulerJobInstanceRecord.class);
        when(record12.getSchedulerJobInstance()).thenReturn(this.job(contextMachine, "Context5", "jobName12"));
        when(record12.getChildContextName()).thenReturn("Context5");
        SchedulerJobInstanceRecord record14 = mock(SchedulerJobInstanceRecord.class);
        when(record14.getSchedulerJobInstance()).thenReturn(this.job(contextMachine, "Context5", "jobName14"));
        when(record14.getChildContextName()).thenReturn("Context5");
        when(this.schedulerJobInstanceService.getJobsToEnableWithinContext(contextMachine.getContext(), "Context5"))
            .thenReturn(List.of(record12, record14));

        contextMachine.reinstateDisabledJobs("Context5");

        assertEquals(InstanceStatus.WAITING, this.job(contextMachine, "Context5", "jobName12").getStatus());
        assertEquals(InstanceStatus.WAITING, this.job(contextMachine, "Context5", "jobName14").getStatus());
        assertEquals(InstanceStatus.PREPARED, contextMachine.getContext().getStatus());
    }

    @Test
    public void disable_job_on_waiting_instance_leaves_root_waiting() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.WAITING);

        contextMachine.disableJob("agentName14-jobName14", "Context5");
        assertEquals(InstanceStatus.WAITING, contextMachine.getContext().getStatus());

        contextMachine.reinstateDisabledJob("agentName14-jobName14", "Context5");
        assertEquals(InstanceStatus.WAITING, contextMachine.getContext().getStatus());
    }

    @Test
    public void disable_and_reinstate_job_on_running_instance_re_evaluates_root_to_running() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.WAITING);
        ContextualisedScheduledProcessEventImpl event = this.scheduledProcessEventInstance("jobName12", "agentName12", false);
        event.setJobStarting(true);
        contextMachine.eventReceived(event);
        assertEquals("Precondition: root running", InstanceStatus.RUNNING, contextMachine.getContext().getStatus());

        // Disable and reinstate put the root to WAITING and re-evaluate it: jobName12 is still running.
        contextMachine.disableJob("agentName13-jobName13", "Context5");
        assertEquals(InstanceStatus.RUNNING, contextMachine.getContext().getStatus());

        contextMachine.reinstateDisabledJob("agentName13-jobName13", "Context5");
        assertEquals(InstanceStatus.RUNNING, contextMachine.getContext().getStatus());
    }

    // ---------------------------------------------------------------------------------------------
    // State change events
    // ---------------------------------------------------------------------------------------------

    @Test
    public void disable_and_reinstate_job_on_prepared_instance_issues_no_state_change_event_for_root() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);
        contextMachine.addContextInstanceStateChangeEventListener(this.stateChangeEvents::add);

        contextMachine.disableJob("agentName14-jobName14", "Context5");
        contextMachine.reinstateDisabledJob("agentName14-jobName14", "Context5");
        this.waitForStateChangeListeners(contextMachine);

        List<ContextInstanceStateChangeEvent> rootEvents = this.stateChangeEvents.stream()
            .filter(event -> event.getContextInstance().getName().equals("Context1"))
            .toList();
        assertEquals("No state change event for the PREPARED root, got: " + rootEvents, 0, rootEvents.size());
    }

    @Test
    public void skip_job_on_prepared_instance_issues_no_state_change_event_for_root() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);
        contextMachine.addContextInstanceStateChangeEventListener(this.stateChangeEvents::add);

        contextMachine.skipJob("agentName14-jobName14", "Context5", true);
        contextMachine.skipJobs("Context5", true);
        this.waitForStateChangeListeners(contextMachine);

        List<ContextInstanceStateChangeEvent> rootEvents = this.stateChangeEvents.stream()
            .filter(event -> event.getContextInstance().getName().equals("Context1"))
            .toList();
        assertEquals("No state change event for the PREPARED root, got: " + rootEvents, 0, rootEvents.size());
    }

    // ---------------------------------------------------------------------------------------------
    // Instances that are not PREPARED are still re-evaluated
    // ---------------------------------------------------------------------------------------------

    @Test
    public void skip_job_on_waiting_instance_leaves_root_waiting() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.WAITING);

        contextMachine.skipJob("agentName14-jobName14", "Context5", true);

        assertEquals(InstanceStatus.WAITING, contextMachine.getContext().getStatus());
    }

    @Test
    public void waiting_instance_moves_to_running_when_job_starts_after_skip() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.WAITING);
        contextMachine.skipJob("agentName14-jobName14", "Context5", true);

        ContextualisedScheduledProcessEventImpl event = this.scheduledProcessEventInstance("jobName12", "agentName12", false);
        event.setJobStarting(true);
        contextMachine.eventReceived(event);

        assertEquals(InstanceStatus.RUNNING, contextMachine.getContextStatus("Context5"));
        assertEquals(InstanceStatus.RUNNING, contextMachine.getContext().getStatus());
    }

    @Test
    public void prepared_instance_stays_prepared_when_every_job_is_skipped() throws Exception {
        ContextMachineImpl contextMachine = this.newContextMachine(InstanceStatus.PREPARED);

        contextMachine.skipJobs("Context2", true);
        contextMachine.skipJobs("Context5", true);

        // Every job of Context3 that waits on none is SKIPPED_COMPLETE, and every nested context is evaluated.
        assertEquals(InstanceStatus.PREPARED, contextMachine.getContext().getStatus());
    }

    // ---------------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------------

    private ContextMachineImpl newContextMachine(InstanceStatus rootStatus) throws Exception {
        ContextTemplate context = this.contextService.getContextTemplate(this.loadDataFile(CONTEXT_FILE));
        ContextInstance contextInstance = this.contextService.getContextInstance(this.loadDataFile(CONTEXT_FILE));
        contextInstance.setStatus(rootStatus);

        this.contextTemplateValidator.validate(context);

        ContextMachineImpl contextMachine = new ContextMachineImpl(context, contextInstance, new ScheduledContextInstanceServiceTestImpl()
            , new HashMap<>(), new HashMap<>(), createInternalJobsMap(context), new HashMap<>(), new HashMap<>(), new HashMap<>()
            , new HashMap<>(), "./target", new HashMap<>(), this.moduleMetadataService, JobLockCacheImpl.instance()
            , this.contextParametersInstanceService, this.scheduledContextService, this.schedulerJobInstanceService
            , this.jobLockCacheInitialisationService, this.contextInstancePublicationService, this.jobUtilsService);
        contextMachine.init();

        assertEquals("Precondition: root status", rootStatus, contextMachine.getContext().getStatus());
        return contextMachine;
    }

    private List<SchedulerJobInstance> job(ContextMachineImpl contextMachine, String childContextName) {
        ContextInstance child = ContextHelper.getChildContextInstance(childContextName, contextMachine.getContext());
        return child.getScheduledJobs();
    }

    private SchedulerJobInstance job(ContextMachineImpl contextMachine, String childContextName, String jobName) {
        return this.job(contextMachine, childContextName).stream()
            .filter(job -> job.getJobName().equals(jobName))
            .findFirst()
            .orElseThrow(() -> new AssertionError("No job " + jobName + " in " + childContextName));
    }

    private static void assertSkipped(SchedulerJobInstance job) {
        assertTrue(job.getJobName() + " should be skipped but is " + job.getStatus(),
            job.getStatus().equals(InstanceStatus.SKIPPED) || job.getStatus().equals(InstanceStatus.SKIPPED_COMPLETE));
        assertTrue(job.getJobName() + " should have its skip flag set", job.isSkip());
    }

    /**
     * State change listeners run on the machine's single status thread. A task submitted after the operation
     * runs only once every event the operation issued has been delivered.
     */
    private void waitForStateChangeListeners(ContextMachineImpl contextMachine) throws Exception {
        ExecutorService executor = (ExecutorService) ReflectionTestUtils.getField(contextMachine, "statusListenerExecutor");
        executor.submit(() -> { }).get(10, TimeUnit.SECONDS);
    }
}
