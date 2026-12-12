package org.ikasan.persistence.initialisation.security;

import org.ikasan.persistence.initialisation.core.DataJobException;
import org.ikasan.persistence.initialisation.core.EveryStartupDataJob;
import org.ikasan.persistence.initialisation.core.InitialDataJobConstants;
import org.ikasan.persistence.initialisation.model.PolicyImpl;
import org.ikasan.spec.security.dao.PolicyDao;
import org.ikasan.spec.security.model.Policy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Adds each baseline policy (baseline-security/policies.json) that the store does not hold. The baseline security
 * data is loaded once per installation, so without this an installation upgraded to a version with a new policy would
 * never get it. Runs on every start; a policy that is already there, and every role, is left as it is.
 */
public class BaselinePolicyTopUpJob implements EveryStartupDataJob
{
    private static final Logger logger = LoggerFactory.getLogger(BaselinePolicyTopUpJob.class);

    private final PolicyDao policyDao;

    public BaselinePolicyTopUpJob(PolicyDao policyDao)
    {
        if (policyDao == null)
        {
            throw new IllegalArgumentException("policyDao cannot be null");
        }
        this.policyDao = policyDao;
    }

    @Override
    public String getJobName()
    {
        return InitialDataJobConstants.BASELINE_POLICY_TOP_UP_JOB_NAME;
    }

    @Override
    public void execute() throws DataJobException
    {
        try
        {
            List<String> added = new ArrayList<>();
            for (BaselineSecurityDataLoader.PolicyData baseline : BaselineSecurityDataLoader.loadPolicies())
            {
                if (policyDao.getPolicyByName(baseline.getName()) == null)
                {
                    Policy policy = new PolicyImpl();
                    policy.setName(baseline.getName());
                    policy.setDescription(baseline.getDescription());
                    policy.setCreatedDateTime(new Date());
                    policy.setUpdatedDateTime(new Date());
                    policyDao.saveOrUpdatePolicy(policy);
                    added.add(baseline.getName());
                }
            }
            if (added.isEmpty())
            {
                logger.debug("every baseline policy is already in the store");
            }
            else
            {
                logger.info("added {} baseline policies the store did not hold: {}", added.size(), added);
            }
        }
        catch (Exception e)
        {
            throw new DataJobException("Failed to add the missing baseline policies", e);
        }
    }
}
