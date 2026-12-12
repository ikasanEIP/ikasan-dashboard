package org.ikasan.persistence.initialisation.core;

/**
 * A data job the {@link DataJobManager} runs each time the dashboard starts, instead of once per installation. It is
 * not recorded in the platform setup, and a failure is logged without stopping the dashboard, so such a job must be
 * safe to run again and must leave alone what is already there.
 */
public interface EveryStartupDataJob extends DataJob
{
}
