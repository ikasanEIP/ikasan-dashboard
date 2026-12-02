package org.ikasan.rest.dashboard;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.CoreMatchers.endsWith;
import static org.hamcrest.CoreMatchers.startsWith;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.Assert.assertEquals;

@RunWith(SpringJUnit4ClassRunner.class)
@SpringBootTest(classes = {JwtAuthenticationController.class, MockedUserServiceTestConfig.class})
@WebAppConfiguration
public class JwtAuthenticationControllerTest extends AbstractRestMvcTest
{
    public static final String AUTHENTICATE_JSON = "/data/authenticate.json";
    public static final String AUTHENTICATION_URI = "/authenticate";
    public static final String IS_AUTHENTICATED_URI = "/isAuthenticated";

    protected MockMvc mvc;

    @Autowired
    WebApplicationContext webApplicationContext;

    @MockitoBean
    protected AuthenticationManager authenticationManager;

    @Before
    public void setUp()
    {
        mvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
    }


    @Test
    public void authenticate_success() throws Exception
    {

        MvcResult mvcResult = mvc.perform(MockMvcRequestBuilders.post(AUTHENTICATION_URI)
            .contentType(MediaType.APPLICATION_JSON_VALUE).content(super.loadDataFile(AUTHENTICATE_JSON))).andReturn();

        int status = mvcResult.getResponse().getStatus();
        assertEquals(HttpStatus.OK.value(), status);
        String content = mvcResult.getResponse().getContentAsString();
        assertThat(content, startsWith("{\"token\":\""));
        assertThat(content, endsWith("\"}"));
    }

    @Test
    public void authenticate_bad_credentials() throws Exception
    {
        MvcResult mvcResult = mvc.perform(MockMvcRequestBuilders.post(AUTHENTICATION_URI)
            .contentType(MediaType.APPLICATION_JSON_VALUE).content("{\"username\": \"readonly\",\"password\": \"123}")).andReturn();

        int status = mvcResult.getResponse().getStatus();
        assertEquals(HttpStatus.BAD_REQUEST.value(), status);
        String content = mvcResult.getResponse().getContentAsString();
        assertEquals( "", content);
    }

    private String token() throws Exception
    {
        String content = mvc.perform(MockMvcRequestBuilders.post(AUTHENTICATION_URI)
            .contentType(MediaType.APPLICATION_JSON_VALUE).content(super.loadDataFile(AUTHENTICATE_JSON)))
            .andReturn().getResponse().getContentAsString();
        return content.substring("{\"token\":\"".length(), content.length() - "\"}".length());
    }

    @Test
    public void isAuthenticated_with_a_valid_token() throws Exception
    {
        String token = token();

        MvcResult mvcResult = mvc.perform(MockMvcRequestBuilders.get(IS_AUTHENTICATED_URI)
            .header("Authorization", "Bearer " + token)).andReturn();

        assertEquals(HttpStatus.OK.value(), mvcResult.getResponse().getStatus());
        assertEquals("{\"token\":\"" + token + "\"}", mvcResult.getResponse().getContentAsString());
    }

    @Test
    public void isAuthenticated_with_a_valid_token_for_the_named_user() throws Exception
    {
        String token = token();
        String user = super.loadDataFile(AUTHENTICATE_JSON);

        MvcResult mvcResult = mvc.perform(MockMvcRequestBuilders.get(IS_AUTHENTICATED_URI)
            .header("Authorization", "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON_VALUE).content(user)).andReturn();

        assertEquals(HttpStatus.OK.value(), mvcResult.getResponse().getStatus());
    }

    @Test
    public void isAuthenticated_with_another_users_token() throws Exception
    {
        MvcResult mvcResult = mvc.perform(MockMvcRequestBuilders.get(IS_AUTHENTICATED_URI)
            .header("Authorization", "Bearer " + token())
            .contentType(MediaType.APPLICATION_JSON_VALUE).content("{\"username\": \"someoneElse\"}")).andReturn();

        assertEquals(HttpStatus.UNAUTHORIZED.value(), mvcResult.getResponse().getStatus());
    }

    @Test
    public void isAuthenticated_without_a_token() throws Exception
    {
        MvcResult mvcResult = mvc.perform(MockMvcRequestBuilders.get(IS_AUTHENTICATED_URI)).andReturn();

        assertEquals(HttpStatus.UNAUTHORIZED.value(), mvcResult.getResponse().getStatus());
    }

    @Test
    public void isAuthenticated_with_a_token_that_is_not_ours() throws Exception
    {
        MvcResult mvcResult = mvc.perform(MockMvcRequestBuilders.get(IS_AUTHENTICATED_URI)
            .header("Authorization", "Bearer not.a.token")).andReturn();

        assertEquals(HttpStatus.UNAUTHORIZED.value(), mvcResult.getResponse().getStatus());
    }

    @Test
    public void authenticate_invalid_user() throws Exception
    {
        MvcResult mvcResult = mvc.perform(MockMvcRequestBuilders.post(AUTHENTICATION_URI)
                                              .contentType(MediaType.APPLICATION_JSON_VALUE).content("{\"username\": \"invalid\",\"password\": \"readonly}")).andReturn();

        int status = mvcResult.getResponse().getStatus();
        assertEquals(HttpStatus.BAD_REQUEST.value(), status);
        String content = mvcResult.getResponse().getContentAsString();
        assertEquals( "", content);
    }
}
