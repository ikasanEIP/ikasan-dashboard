![IKASAN](../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Job plan builders

Fluent builders that create a job plan (in code, a *context template*) in Java, instead of drawing it in the dashboard or writing its JSON by hand.

`ContextTemplateBuilder` builds the plan, and has a `get...Builder()` method for each of its parts: jobs, dependencies, logical groupings (and, or, not), parameters, locks and child plans. The builders of the job types are in the package `org.ikasan.job.orchestration.builder.job`.

```java
ContextTemplateBuilder builder = new ContextTemplateBuilder();

ContextTemplate plan = builder
    .withName("My plan")
    .withDescription("What it is for")
    .withTimeWindowStartCronExpression("0 0 6 ? * * *")  // starts at 06:00
    .withContextTtlMilliseconds(12 * 60 * 60 * 1000L)    // ends 12 hours later
    .addContextParameter(builder.getContextParameterBuilder()
        .withName("region").withDefaultValue("EU").build())
    .addSchedulerJob(builder.getSchedulerJobBuilder()
        .withJobName("extract").withAgentName("scheduler-agent").build())
    .addSchedulerJob(builder.getSchedulerJobBuilder()
        .withJobName("load").withAgentName("scheduler-agent").build())
    .addJobDependency(builder.getJobDependencyBuilder()   // load waits for extract
        .withAgentName("scheduler-agent").withJobName("load")
        .withLogicalGrouping(builder.getLogicalGroupingBuilder()
            .addAnd(builder.getJobAndBuilder()
                .withAgentName("scheduler-agent").withJobName("extract").build())
            .build())
        .build())
    .build();
```

- The plan only *names* its jobs. What a job does (its command, schedule or file) is built with that job type's own builder, such as `InternalEventDrivenJobBuilder`, and stored beside the plan.
- The tests of this module (`src/test/java`) hold more examples.
- The [job plan builder archetype](../../developer/mvn-archetype/ikasan-job-plan-builder-demo/Readme.md) creates a whole project that builds a plan and its jobs.
- How a plan runs is in [the scheduler](../../../docs/scheduler.md).
