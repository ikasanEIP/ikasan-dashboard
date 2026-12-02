package org.ikasan.testharness.it.rest;

import org.ikasan.testharness.junit.HarnessSession;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.junit.Scenarios;
import org.ikasan.testharness.junit.Unauthenticated;
import org.ikasan.testharness.support.DashboardApi;
import org.ikasan.testharness.support.Personas;
import org.ikasan.testharness.support.Scenario;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The dashboard's REST api, endpoint by endpoint (expectations/rest/endpoints.yaml): what the REST user gets, and that
 * callers without a token (401) and dashboard users without a REST authority (403) are refused. No browser.
 */
@HarnessTest
@Tag("rest")
@Tag(Scenarios.PORTABLE)
@Unauthenticated
class RestContractIT
{
    /**
     * @param refusedAs         a persona (data/personas.yaml) without a REST authority, who must get 403; usually the
     *                          file's {@code defaults}. Without one the check is left out.
     * @param refusesOtherUsers false for an endpoint that answers any authenticated caller
     */
    record Input(String method, String path, String body, String accept, String refusedAs, Boolean refusesOtherUsers) {}

    record Expect(Integer status, List<String> contains, List<String> excludes) {}

    static Stream<Scenario> scenarios()
    {
        return Scenarios.load("rest/endpoints", "rest", Scenarios.PORTABLE);
    }

    /** {from} 30 days ago, {to} tomorrow, as epoch millis. */
    static String path(String template)
    {
        long now = System.currentTimeMillis();
        return template.replace("{from}", String.valueOf(now - Duration.ofDays(30).toMillis()))
            .replace("{to}", String.valueOf(now + Duration.ofDays(1).toMillis()));
    }

    @ParameterizedTest(name = "{0}", allowZeroInvocations = true)
    @MethodSource("scenarios")
    void endpoint(Scenario scenario, HarnessSession session)
    {
        org.junit.jupiter.api.Assumptions.assumeTrue(scenario.skip() == null, scenario.skip());
        Input in = scenario.input(Input.class);
        Expect expect = scenario.expect() == null ? new Expect(null, null, null) : scenario.expect(Expect.class);
        String path = path(in.path());
        String what = in.method() + " " + path;

        DashboardApi rest = new DashboardApi(session.config());
        HttpResponse<String> ok = in.accept() == null ? rest.call(in.method(), path, in.body())
            : rest.call(in.method(), path, in.body(), in.accept());
        assertThat(ok.statusCode()).as(what + " as the REST user: " + snippet(ok.body()))
            .isEqualTo(expect.status() == null ? 200 : expect.status());
        if (expect.contains() != null)
        {
            assertThat(ok.body()).as(what + " body").contains(expect.contains());
        }
        if (expect.excludes() != null)
        {
            assertThat(ok.body()).as(what + " body").doesNotContain(expect.excludes());
        }

        assertThat(rest.callWithoutToken(in.method(), path, in.body()).statusCode()).as(what + " without a token")
            .isEqualTo(401);

        if (in.refusedAs() != null && !Boolean.FALSE.equals(in.refusesOtherUsers()))
        {
            session.authenticatedState(in.refusedAs());
            DashboardApi reader = new DashboardApi(session.config(), in.refusedAs(), Personas.load().password());
            String accept = in.accept() == null ? "application/json" : in.accept();
            assertThat(reader.call(in.method(), path, in.body(), accept).statusCode())
                .as(what + " as " + in.refusedAs() + " (no REST authority)").isEqualTo(403);
        }
    }

    private static String snippet(String body)
    {
        return body == null ? "" : body.substring(0, Math.min(300, body.length()));
    }
}
