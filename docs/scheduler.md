![IKASAN](../ikasaneip/developer/docs/quickstart-images/Ikasan-title-transparent.png)

# The scheduler

How a job plan becomes running jobs. The words are in the [vocabulary](../ARCHITECTURE.md#vocabulary); the procedure for changing this code is [change the scheduler](../skills/change-the-scheduler/SKILL.md).

## The parts

| Part | Class (in `ikasaneip/job-orchestration/core` unless noted) | Does |
|---|---|---|
| Plan schedule | `ContextInstanceSchedulerServiceImpl` | Quartz jobs that start and end instances |
| Registration | `ContextInstanceRegistrationServiceImpl` (`service`) | Creates an instance and its context machine, and takes them down |
| Recovery | `ContextInstanceRecoveryManager` | Rebuilds the machines of live instances when the dashboard starts |
| Context machine | `ContextMachineImpl` | Drives one instance |
| Job logic | `JobLogicMachine` | Decides which jobs an event allows to run |
| Calls to the leader | `ContextMachineRestImpl` (`rest/rest-dashboard-client`) | Stands in for a machine on another node |
| Machine lookup | `ContextMachineCache` | Finds a machine: a local one, or one that calls the leader |
| Job locks | `JobLockCacheImpl` | Limits which jobs run together |
| Inbound events | `ScheduledProcessEventController` (`rest/rest-dashboard`), `ScheduleProcessInboundProducer` | Take agents' events to the right machine |
| Calls to agents | `JobInitiationServiceImpl` and others (`rest/rest-module-client`) | Start jobs, provision them, publish instances |

## Life of an instance

```mermaid
stateDiagram-v2
    [*] --> PREPARED: made ahead of its window
    PREPARED --> WAITING: time window starts
    [*] --> WAITING: created by an operator
    WAITING --> RUNNING: a job starts
    RUNNING --> COMPLETE: all jobs are done
    RUNNING --> ERROR: a job fails
    ERROR --> RUNNING: job reset or run again
    COMPLETE --> ENDED: time window ends
    RUNNING --> ENDED: time window ends
    ERROR --> ENDED: time window ends
    ENDED --> [*]
```

This shows the usual path; operators can change states in more ways.

1. **Prepare.** For an enabled plan, the next instance is created ahead of time, as `PREPARED`, so parameters can be set and jobs held before it begins. It ignores events until then.
2. **Start.** At the start of the time window (`timeWindowStartCronExpression`) the machine is initialised. A plan is not started when it is disabled, when it falls in a blackout window, when its time to live is zero, or when it is still running and may not run concurrently.
3. **Run.** Events arrive, and jobs are started as their dependencies are met.
4. **End.** When the plan's time to live (`contextTtlMilliseconds`) is over, the instance is removed from the agents, queued jobs are released, running ones are killed, the instance is saved as `ENDED`, and its queues are deleted. An operator can have an instance run until it is ended by hand.

Jobs have statuses of their own as well, among them `ON_HOLD`, `SKIPPED`, `DISABLED`, `LOCK_QUEUED`, `KILLED` and `ERROR_ACKNOWLEDGED` (`InstanceStatus`, in the core jars).

## Job types

| Type | Completed by |
|---|---|
| Command (`InternalEventDrivenJob`) | An agent, which runs the command when the dashboard tells it to |
| Scheduled (`QuartzScheduleDrivenJob`) | An agent, on the job's own cron schedule |
| File (`FileEventDrivenJob`) | An agent, when the file arrives |
| Global event (`GlobalEventJob`) | The dashboard. The event goes to every started instance in the same environment group that has it |
| Local event (`LocalEventJob`) | The dashboard, within the same instance. It lets one child plan wait for another |
| Start, terminal, bridging (`ContextStartJob`, `ContextTerminalJob`, `BridgingJob`) | The dashboard, within the same instance |

## The path of an event

1. An agent calls `PUT /rest/event/scheduled` when a job starts and when it ends.
2. The controller puts the event on `dashboard-inbound-queue` and returns. The agent does not wait for it to be handled.
3. The Ikasan flow *Scheduled Process Event Inbound Flow* reads the queue and hands the event to `ScheduleProcessInboundProducer`, which finds the instance's machine. The machine gets it when the transaction commits.
4. The machine puts it on its **own inbound queue**, and one thread works through that queue. Events of one instance are therefore handled in order.
5. `JobLogicMachine` works out which jobs can run now. They go to the **outbound queue**, through a job lock if they need one.
6. A second thread sends each to its agent.

When something goes wrong:

| Case | What happens |
|---|---|
| Handling fails inside the machine | Retried, then moved to the instance's **dead letter queue**, where an operator resubmits or deletes it. See [retries](../ikasaneip/job-orchestration/core/ErrorRetriesAndDeadLetterQueue.md) |
| The instance is not known | `InvalidContextInstanceIdException`: the event is excluded, as any Ikasan flow would |
| The instance has ended | The event is dropped, and the agent is told to remove the instance |
| The instance is `PREPARED` | The event is dropped |
| The event has no instance id | It is recorded as an error, and the event is dropped |

## Getting jobs to the agents

A plan is stored in the dashboard, and its jobs are **provisioned** to their agents (`PUT /rest/jobProvision` on the agent). Uploading a plan does this when `scheduler.provision.jobs.on.upload` is `true`. When an instance starts, the agents are told of it (`/rest/contextInstance`), so they can fire scheduled and file jobs for it.

Plans are JSON. They come from an upload, the editor, `PUT /rest/provision/context`, or Java, with the [builders](../ikasaneip/job-orchestration/builder/readme.md).

## Several nodes

Read [clustering](../ARCHITECTURE.md#clustering) before you run more than one. The short form: **set `context.lifecycle.active=false` on every node that must not run instances**. Leadership alone does not do it, and there is no automatic takeover. **Agents must send their events to the node that runs the instances**: the inbound flow looks only for a local machine, and an event that reaches another node is excluded.

## More

- [Context machine](../ikasaneip/job-orchestration/docs/ContextMachine.md): the class in detail
- [Job lock cache](../ikasaneip/job-orchestration/core/README.md)
- [Scheduler tests](../ikasaneip/test-harness/README.md#scheduler): the fake agent and the test job plans
