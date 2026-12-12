package org.ikasan.persistence.initialisation.security;

import org.ikasan.persistence.initialisation.core.DataJobException;
import org.ikasan.persistence.initialisation.core.EveryStartupDataJob;
import org.ikasan.persistence.initialisation.core.InitialDataJobConstants;
import org.ikasan.persistence.initialisation.model.PolicyImpl;
import org.ikasan.spec.security.dao.PolicyDao;
import org.ikasan.spec.security.model.Policy;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * An installation upgraded to a version with a new baseline policy gets it; one that has them all is left alone.
 */
public class BaselinePolicyTopUpJobTest
{
    private PolicyDao policyDao;
    private BaselinePolicyTopUpJob job;
    private int baselinePolicies;

    @Before
    public void setup() throws Exception
    {
        policyDao = mock(PolicyDao.class);
        job = new BaselinePolicyTopUpJob(policyDao);
        baselinePolicies = BaselineSecurityDataLoader.loadPolicies().size();
    }

    @Test(expected = IllegalArgumentException.class)
    public void a_policy_dao_is_required()
    {
        new BaselinePolicyTopUpJob(null);
    }

    @Test
    public void it_runs_on_every_start_under_its_own_name()
    {
        Assert.assertTrue(job instanceof EveryStartupDataJob);
        Assert.assertEquals(InitialDataJobConstants.BASELINE_POLICY_TOP_UP_JOB_NAME, job.getJobName());
    }

    @Test
    public void a_store_holding_every_baseline_policy_is_left_alone() throws Exception
    {
        when(policyDao.getPolicyByName(anyString())).thenReturn(new PolicyImpl());

        job.execute();

        verify(policyDao, times(baselinePolicies)).getPolicyByName(anyString());
        verify(policyDao, never()).saveOrUpdatePolicy(any());
    }

    @Test
    public void only_the_missing_policy_is_added_with_its_baseline_description() throws Exception
    {
        when(policyDao.getPolicyByName(anyString())).thenReturn(new PolicyImpl());
        when(policyDao.getPolicyByName("module-designer-admin")).thenReturn(null);
        ArgumentCaptor<Policy> saved = ArgumentCaptor.forClass(Policy.class);

        job.execute();

        verify(policyDao, times(1)).saveOrUpdatePolicy(saved.capture());
        Policy added = saved.getValue();
        Assert.assertEquals("module-designer-admin", added.getName());
        Assert.assertEquals("Module designer admin policy.", added.getDescription());
        Assert.assertNotNull(added.getCreatedDateTime());
        Assert.assertNotNull(added.getUpdatedDateTime());
    }

    @Test
    public void an_empty_store_gets_every_baseline_policy() throws Exception
    {
        ArgumentCaptor<Policy> saved = ArgumentCaptor.forClass(Policy.class);

        job.execute();

        verify(policyDao, times(baselinePolicies)).saveOrUpdatePolicy(saved.capture());
        List<String> names = saved.getAllValues().stream().map(Policy::getName).toList();
        Assert.assertTrue(names.contains("ALL"));
        Assert.assertTrue(names.contains("module-designer-admin"));
    }

    @Test
    public void a_store_failure_is_reported_as_a_data_job_failure()
    {
        when(policyDao.getPolicyByName(anyString())).thenThrow(new RuntimeException("store down"));

        DataJobException thrown = Assert.assertThrows(DataJobException.class, () -> job.execute());

        Assert.assertEquals("store down", thrown.getCause().getMessage());
    }
}
