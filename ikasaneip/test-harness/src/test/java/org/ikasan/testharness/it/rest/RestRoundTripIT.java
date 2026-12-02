package org.ikasan.testharness.it.rest;

import org.ikasan.testharness.junit.HarnessSession;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.junit.Unauthenticated;
import org.ikasan.testharness.support.DashboardApi;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * REST endpoints that change data, read back through the api: a module's metadata registered and listed, flow
 * invocation metrics harvested and queried (all, by module, by flow, counted, paged), and a module assigned to roles;
 * malformed or unknown input refused with 400. Uses uniquely named modules, so nothing else is affected. No browser.
 */
@HarnessTest
@Tag("rest")
@Tag("mutating")
@Unauthenticated
class RestRoundTripIT
{
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Duration WAIT = Duration.ofSeconds(30);

    private static String module(String what)
    {
        return "harness-rest-" + what + "-" + System.nanoTime();
    }

    private static void register(DashboardApi rest, String module)
    {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("name", module);
        metadata.put("type", "INTEGRATION_MODULE");
        metadata.put("url", "http://localhost:1/" + module);
        metadata.put("protocol", "http");
        metadata.put("host", "localhost");
        metadata.put("port", 1);
        metadata.put("context", module);
        metadata.put("description", "Registered by RestRoundTripIT");
        metadata.put("flows", List.of(Map.of("name", "Rest Flow")));
        rest.request("PUT", "/rest/module/metadata", JSON.writeValueAsString(metadata));
    }

    /** GET until the body satisfies the condition (stores index writes a moment later), or fail with the last body. */
    private static String getUntil(DashboardApi rest, String path, Predicate<String> condition, String what)
    {
        long deadline = System.nanoTime() + WAIT.toNanos();
        String body = "";
        while (System.nanoTime() < deadline)
        {
            HttpResponse<String> res = rest.call("GET", path, null);
            body = res.body();
            if (res.statusCode() == 200 && condition.test(body))
            {
                return body;
            }
            sleep(500);
        }
        throw new AssertionError(what + ": GET " + path + " last answered " + body.substring(0, Math.min(500, body.length())));
    }

    private static void sleep(long millis)
    {
        try
        {
            Thread.sleep(millis);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    @Tag("smoke")
    void registeredModuleIsListed(HarnessSession session)
    {
        DashboardApi rest = new DashboardApi(session.config());
        String module = module("meta");
        register(rest, module);

        getUntil(rest, "/rest/modules", b -> b.contains(module), "the registered module in /rest/modules");
        getUntil(rest, "/rest/data-sharing/module-metadata?moduleNames=" + module, b -> b.contains("Rest Flow"),
            "the registered module's metadata");

        HttpResponse<String> malformed = rest.call("PUT", "/rest/module/metadata", "{ not json");
        assertThat(malformed.statusCode()).as("malformed module metadata").isEqualTo(400);
    }

    @Test
    void harvestedMetricsAreQueriedByModuleAndFlow(HarnessSession session)
    {
        DashboardApi rest = new DashboardApi(session.config());
        String module = module("metrics");
        long now = System.currentTimeMillis();
        List<Map<String, Object>> metrics = List.of(
            Map.of("moduleName", module, "flowName", "Rest Flow", "invocationStartTime", now - 2000,
                "invocationEndTime", now - 1500, "finalAction", "Publish", "expiry", now + Duration.ofDays(1).toMillis()),
            Map.of("moduleName", module, "flowName", "Other Flow", "invocationStartTime", now - 1000,
                "invocationEndTime", now - 500, "finalAction", "Filter", "expiry", now + Duration.ofDays(1).toMillis()));
        rest.request("PUT", "/rest/harvest/metrics", JSON.writeValueAsString(metrics));

        String from = String.valueOf(now - Duration.ofMinutes(10).toMillis());
        String to = String.valueOf(now + Duration.ofMinutes(10).toMillis());
        String ofModule = getUntil(rest, "/rest/metrics/" + module + "/" + from + "/" + to,
            b -> b.contains("Rest Flow") && b.contains("Other Flow"), "both flows' metrics of the module");
        assertThat(ofModule).contains("Publish", "Filter");

        String ofFlow = getUntil(rest, "/rest/metrics/" + module + "/Rest%20Flow/" + from + "/" + to,
            b -> b.contains("Rest Flow"), "the flow's metrics");
        assertThat(ofFlow).as("metrics of one flow").doesNotContain("Other Flow");

        getUntil(rest, "/rest/metrics/count/" + module + "/" + from + "/" + to, b -> b.trim().matches(".*\\b2\\b.*"),
            "a count of 2 for the module");
        String page = getUntil(rest, "/rest/metrics/paged/" + module + "/" + from + "/" + to + "/0/1",
            b -> b.contains("Flow"), "the first page of one");
        assertThat(page.contains("Rest Flow") ^ page.contains("Other Flow")).as("one metric on a page of one: " + page)
            .isTrue();

        assertThat(rest.call("PUT", "/rest/harvest/metrics", "[{ not json").statusCode()).as("malformed metrics")
            .isEqualTo(400);
    }

    /** The modules assigned to a role, as its stored document lists them. */
    private static String roleModules(HarnessSession session, String role)
    {
        try (org.ikasan.testharness.seed.Seeder seeder = org.ikasan.testharness.seed.Seeder.create(session.config()))
        {
            return seeder.dump(List.of("securityRole")).stream().filter(r -> role.equals(r.get("name")))
                .map(r -> String.valueOf(r.get("roleModuleRelatedEntity"))).findFirst()
                .orElseThrow(() -> new AssertionError("no role " + role + " in the store"));
        }
    }

    @Test
    void moduleIsAssignedToRoles(HarnessSession session)
    {
        DashboardApi rest = new DashboardApi(session.config());
        String module = module("roles");
        register(rest, module);
        getUntil(rest, "/rest/modules", b -> b.contains(module), "the registered module");

        assertThat(roleModules(session, "AdminUser")).as("AdminUser's modules before").doesNotContain(module);
        assertThat(rest.call("POST", "/rest/security/module/roles?moduleName=" + module, "[\"AdminUser\"]").statusCode())
            .as("assign the module to AdminUser").isEqualTo(200);
        // no endpoint reads a role's modules back: the role itself is read from the store
        long deadline = System.nanoTime() + WAIT.toNanos();
        String modules = roleModules(session, "AdminUser");
        while (!modules.contains(module) && System.nanoTime() < deadline)
        {
            try
            {
                Thread.sleep(500);
            }
            catch (InterruptedException e)
            {
                Thread.currentThread().interrupt();
                break;
            }
            modules = roleModules(session, "AdminUser");
        }
        assertThat(modules).as("the modules of role AdminUser, as stored").contains(module);

        HttpResponse<String> unknownModule = rest.call("POST", "/rest/security/module/roles?moduleName=no-such-module-"
            + System.nanoTime(), "[\"AdminUser\"]");
        assertThat(unknownModule.statusCode()).as("an unknown module").isEqualTo(400);
        assertThat(unknownModule.body()).contains("does not exist");

        assertThat(rest.call("POST", "/rest/security/module/roles?moduleName=" + module, "[\"no-such-role\"]").statusCode())
            .as("an unknown role").isEqualTo(400);
        assertThat(rest.call("POST", "/rest/security/module/roles?moduleName=" + module, "[]").statusCode())
            .as("no roles").isEqualTo(400);
    }
}
