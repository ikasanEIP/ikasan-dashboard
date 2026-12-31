package org.ikasan.dashboard.ui.visualisation.util;

import org.ikasan.dashboard.business.stream.link.StreamAccess;
import org.ikasan.dashboard.ui.util.SecurityConstants;
import org.ikasan.spec.security.model.IkasanPrincipal;
import org.ikasan.spec.security.model.Role;
import org.ikasan.spec.security.model.RoleModule;
import org.ikasan.spec.security.model.User;
import org.ikasan.security.service.authentication.IkasanAuthentication;
import org.ikasan.spec.metadata.ModuleMetadataSearchResults;
import org.ikasan.spec.metadata.model.ModuleMetaData;
import org.ikasan.spec.metadata.service.ModuleMetaDataService;
import org.ikasan.spec.module.ModuleType;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * What users with each authority see of the business streams. The roles of the user have the module orders, and there is an agent.
 */
public class BusinessStreamAccessTest
{
    private final IkasanAuthentication authentication = Mockito.mock(IkasanAuthentication.class);
    private final ModuleMetaDataService modules = Mockito.mock(ModuleMetaDataService.class);

    @Before
    public void setUp()
    {
        RoleModule module = Mockito.mock(RoleModule.class);
        Mockito.when(module.getModuleName()).thenReturn("orders");
        Role role = Mockito.mock(Role.class);
        Mockito.when(role.getRoleModules()).thenReturn(Set.of(module));
        IkasanPrincipal principal = Mockito.mock(IkasanPrincipal.class);
        Mockito.when(principal.getRoles()).thenReturn(Set.of(role));
        User user = Mockito.mock(User.class);
        Mockito.when(user.getPrincipals()).thenReturn(Set.of(principal));
        Mockito.when(authentication.getPrincipal()).thenReturn(user);

        ModuleMetaData agent = Mockito.mock(ModuleMetaData.class);
        Mockito.when(agent.getName()).thenReturn("agent");
        Mockito.when(modules.find(List.of(), ModuleType.SCHEDULER_AGENT, 0, 10000)).thenReturn(new ModuleMetadataSearchResults(List.of(agent), 1, 0));
    }

    @Test
    public void usersWithAccessToAllModulesSeeEverything()
    {
        for(String authority : List.of(SecurityConstants.ALL_AUTHORITY, SecurityConstants.WIRETAP_ALL_MODULES_READ, SecurityConstants.ERROR_ALL_MODULES_WRITE,
            SecurityConstants.EXCLUSION_ALL_MODULES_ADMIN, SecurityConstants.REPLAY_ALL_MODULES_READ)) {
            assertAccess(authority, true, "orders", "billing", "agent");
        }
    }

    /** Every stream, but not the configuration of every module. */
    @Test
    public void businessStreamAdministratorsSeeEveryStreamAndTheirOwnModules()
    {
        assertAccess(SecurityConstants.BUSINESS_STREAM_ADMIN, true, "orders");
    }

    @Test
    public void otherUsersSeeTheirOwnModules()
    {
        assertAccess(SecurityConstants.BUSINESS_STREAM_READ, false, "orders");
        assertAccess(SecurityConstants.WIRETAP_READ, false, "orders");
        assertAccess(SecurityConstants.SCHEDULER_ADMIN, false, "orders", "agent");
    }

    private void assertAccess(String authority, boolean everyStream, String... visibleModules)
    {
        Mockito.when(authentication.hasGrantedAuthority(Mockito.anyString())).thenAnswer(call -> authority.equals(call.getArgument(0)));

        StreamAccess access = BusinessStreamAccess.of(authentication, modules);

        assertEquals(everyStream, access.everyStream(), authority);
        for(String module : List.of("orders", "billing", "agent")) {
            assertEquals(List.of(visibleModules).contains(module), access.module().test(module), authority + " " + module);
        }
    }
}
