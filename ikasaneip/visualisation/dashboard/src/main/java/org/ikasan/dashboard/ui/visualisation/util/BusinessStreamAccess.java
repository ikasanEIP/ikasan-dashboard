package org.ikasan.dashboard.ui.visualisation.util;

import org.ikasan.dashboard.business.stream.link.StreamAccess;
import org.ikasan.dashboard.security.SecurityUtils;
import org.ikasan.dashboard.ui.util.SecurityConstants;
import org.ikasan.security.service.authentication.IkasanAuthentication;
import org.ikasan.spec.metadata.ModuleMetadataSearchResults;
import org.ikasan.spec.metadata.model.ModuleMetaData;
import org.ikasan.spec.metadata.service.ModuleMetaDataService;
import org.ikasan.spec.module.ModuleType;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Which business streams a user is listed: every one for users with access to all modules and for business stream
 * administrators, and for others those with a flow of a module they may see.
 */
public final class BusinessStreamAccess
{
    private static final List<String> ALL_MODULES = List.of(
        SecurityConstants.ALL_AUTHORITY,
        SecurityConstants.WIRETAP_ALL_MODULES_READ,
        SecurityConstants.WIRETAP_ALL_MODULES_WRITE,
        SecurityConstants.WIRETAP_ALL_MODULES_ADMIN,
        SecurityConstants.EXCLUSION_ALL_MODULES_READ,
        SecurityConstants.EXCLUSION_ALL_MODULES_WRITE,
        SecurityConstants.EXCLUSION_ALL_MODULES_ADMIN,
        SecurityConstants.ERROR_ALL_MODULES_READ,
        SecurityConstants.ERROR_ALL_MODULES_WRITE,
        SecurityConstants.ERROR_ALL_MODULES_ADMIN,
        SecurityConstants.REPLAY_ALL_MODULES_READ,
        SecurityConstants.REPLAY_ALL_MODULES_WRITE,
        SecurityConstants.REPLAY_ALL_MODULES_ADMIN);

    private BusinessStreamAccess() {}

    /**
     * What a user may see when they search the business streams.
     */
    public static StreamAccess of(IkasanAuthentication authentication, ModuleMetaDataService moduleMetaDataService)
    {
        if(seesAllModules(authentication)) {
            return new StreamAccess(true, module -> true);
        }
        return new StreamAccess(seesEveryStream(authentication), accessibleModules(authentication, moduleMetaDataService)::contains);
    }

    /**
     * @return true when the user is listed every business stream.
     */
    public static boolean seesEveryStream(IkasanAuthentication authentication)
    {
        return seesAllModules(authentication) || authentication.hasGrantedAuthority(SecurityConstants.BUSINESS_STREAM_ADMIN);
    }

    /**
     * The modules a user without access to all of them may see: those of their roles, and the agents for scheduler
     * administrators.
     */
    public static Set<String> accessibleModules(IkasanAuthentication authentication, ModuleMetaDataService moduleMetaDataService)
    {
        Set<String> accessibleModules = new HashSet<>(SecurityUtils.getAccessibleModules(authentication));

        if(authentication.hasGrantedAuthority(SecurityConstants.SCHEDULER_ADMIN)) {
            ModuleMetadataSearchResults agents = moduleMetaDataService.find(List.of(), ModuleType.SCHEDULER_AGENT, 0, 10000);
            if(agents != null) {
                agents.getResultList().stream().map(ModuleMetaData::getName).forEach(accessibleModules::add);
            }
        }

        return accessibleModules;
    }

    private static boolean seesAllModules(IkasanAuthentication authentication)
    {
        return ALL_MODULES.stream().anyMatch(authentication::hasGrantedAuthority);
    }
}
