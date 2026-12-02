package org.ikasan.testharness.seed;

import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.config.HarnessConfig;
import org.ikasan.testharness.support.Compose;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** When the harness may wipe a datastore it did not start, and what it says when it may not. No datastore is used. */
class StoreGuardTest
{
    private static final String PRODUCTION = "(^|[^a-z])(prod|production|prd|live)([^a-z]|$)";
    private static final String NAME = "db.example.com:27017/ikasan_harness/ikasan";

    /** A datastore as the guard sees it: its documents by type. */
    private static final class Store implements Seeder
    {
        final List<Map<String, Object>> documents = new ArrayList<>();

        Store(int foreignDocuments)
        {
            for (int i = 0; i < foreignDocuments; i++)
            {
                documents.add(Map.of("id", "doc-" + i, "type", "wiretap"));
            }
        }

        @Override public void wipe(List<String> preserve) { documents.removeIf(d -> !preserve.contains(d.get("type"))); }
        @Override public void load(List<Map<String, Object>> docs) { documents.addAll(docs); }
        @Override public void delete(List<String> ids) { documents.removeIf(d -> ids.contains(d.get("id"))); }
        @Override public long count(String type) { return documents.stream().filter(d -> type.equals(d.get("type"))).count(); }
        @Override public List<Map<String, Object>> dump(List<String> types) { return documents; }
        @Override public long total() { return documents.size(); }
        @Override public String serverVersion() { return "1.0"; }
        @Override public List<String> problems() { return List.of(); }
        @Override public void close() {}
    }

    private static HarnessConfig config(String env, String... settings)
    {
        Properties props = new Properties();
        for (String setting : settings)
        {
            props.setProperty("harness." + setting.substring(0, setting.indexOf('=')), setting.substring(setting.indexOf('=') + 1));
        }
        return ConfigLoader.load(env, Map.of(), props);
    }

    @Test
    void anEmptyDatastoreIsClaimed()
    {
        StoreGuard.Verdict verdict = StoreGuard.decide(NAME, 0, false, List.of(), PRODUCTION);
        assertThat(verdict.allowed()).isTrue();
        assertThat(verdict.claim()).isTrue();
    }

    @Test
    void aClaimedDatastoreIsWipedAgainWithoutAsking()
    {
        StoreGuard.Verdict verdict = StoreGuard.decide(NAME, 500, true, List.of(), PRODUCTION);
        assertThat(verdict.allowed()).isTrue();
        assertThat(verdict.claim()).isFalse();
    }

    @Test
    void aDatastoreHoldingSomebodysDataIsRefusedWithTheLineThatAllowsIt()
    {
        StoreGuard.Verdict verdict = StoreGuard.decide(NAME, 42, false, List.of("other.example.com/x/y"), PRODUCTION);
        assertThat(verdict.allowed()).isFalse();
        assertThat(verdict.reason()).contains("holds 42 document(s)").contains("allowWipe: [\"" + NAME + "\"]");
    }

    @Test
    void aDatastoreNamedInAllowWipeIsClaimed()
    {
        StoreGuard.Verdict verdict = StoreGuard.decide(NAME, 42, false, List.of(NAME), PRODUCTION);
        assertThat(verdict.allowed()).isTrue();
        assertThat(verdict.claim()).isTrue();
    }

    @Test
    void aProductionLookingNameIsRefusedEvenWhenAllowedOrClaimed()
    {
        for (String name : List.of("db.example.com:27017/ikasan_prod/ikasan", "prod-db.example.com:27017/ikasan/ikasan",
            "http://solr.example.com:8983/solr/ikasan-live", "db/PRODUCTION/ikasan", "db/ikasan_prd/ikasan"))
        {
            StoreGuard.Verdict verdict = StoreGuard.decide(name, 5, true, List.of(name), PRODUCTION);
            assertThat(verdict.allowed()).as(name).isFalse();
            assertThat(verdict.reason()).contains("looks like a production datastore");
        }
        // words that only contain the letters are not production
        for (String name : List.of("db/product_tests/ikasan", "db/delivery/ikasan", "reproduce.example.com/ikasan/ikasan"))
        {
            assertThat(StoreGuard.decide(name, 0, false, List.of(), PRODUCTION).allowed()).as(name).isTrue();
        }
    }

    @Test
    void theDockerDatastoreTheHarnessStartsIsNotGuarded()
    {
        HarnessConfig config = config("compose-mongo");
        Store store = new Store(10);

        assertThat(StoreGuard.guards(config)).isFalse();
        StoreGuard.claimOrRefuse(config, store);
        assertThat(store.count(StoreGuard.MARKER)).as("no marker is written").isZero();
        assertThat(StoreGuard.preserve(config)).doesNotContain(StoreGuard.MARKER);
    }

    @Test
    void somebodysDatastoreIsClaimedOnceAndItsMarkerSurvivesTheWipe()
    {
        for (String env : List.of("local-mongo", "hybrid-mongo", "local-solr", "hybrid-solr", "external"))
        {
            HarnessConfig config = config(env);
            Store store = new Store(0);
            assertThat(StoreGuard.guards(config)).as(env).isTrue();

            StoreGuard.claimOrRefuse(config, store);
            assertThat(store.count(StoreGuard.MARKER)).as("marker after the first run on " + env).isEqualTo(1);
            store.load(List.of(Map.of("id", "w1", "type", "wiretap")));
            store.wipe(StoreGuard.preserve(config));
            assertThat(store.total()).as("only the marker is left").isEqualTo(1);

            store.load(List.of(Map.of("id", "w2", "type", "wiretap")));
            StoreGuard.claimOrRefuse(config, store);
            assertThat(store.count(StoreGuard.MARKER)).as("still one marker").isEqualTo(1);
            StoreGuard.requireClaimed(config, store);
        }
    }

    @Test
    void somebodysDataIsNeverWipedOrWrittenTo()
    {
        HarnessConfig config = config("local-mongo", "mongo.uri=mongodb://user:secret@db.example.com:27017/", "mongo.database=orders");
        Store store = new Store(3);

        assertThatThrownBy(() -> StoreGuard.claimOrRefuse(config, store)).isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("will not wipe mongo db.example.com:27017/orders/ikasan")
            .hasMessageContaining("allowWipe: [\"db.example.com:27017/orders/ikasan\"]")
            .hasMessageNotContaining("secret");
        assertThatThrownBy(() -> StoreGuard.requireClaimed(config, store)).hasMessageContaining("has not claimed it");
        assertThat(store.total()).as("nothing was written").isEqualTo(3);

        HarnessConfig allowed = config("local-mongo", "mongo.uri=mongodb://user:secret@db.example.com:27017/", "mongo.database=orders",
            "seed.allowWipe=db.example.com:27017/orders/ikasan");
        StoreGuard.requireClaimed(allowed, store);
        StoreGuard.claimOrRefuse(allowed, store);
        assertThat(store.count(StoreGuard.MARKER)).isEqualTo(1);
    }

    @Test
    void datastoresAreNamedWithoutTheirCredentials()
    {
        assertThat(StoreGuard.name(config("local-mongo", "mongo.uri=mongodb+srv://user:p%40ss@cluster0.example.net/?retryWrites=true",
            "mongo.database=ikasan_harness"))).isEqualTo("cluster0.example.net/ikasan_harness/ikasan");
        assertThat(StoreGuard.name(config("local-solr", "solr.url=https://admin:secret@solr.example.com:8983/solr/", "solr.core=tests")))
            .isEqualTo("https://***@solr.example.com:8983/solr/tests");
        assertThat(StoreGuard.mask("failed: mongodb://user:secret@host:27017/db and http://a:b@solr/solr"))
            .isEqualTo("failed: mongodb://***@host:27017/db and http://***@solr/solr");
    }

    /** With the dashboard in docker, this machine is host.docker.internal to it. */
    @Test
    void aLocalDatastoreAddressIsRewrittenForTheDashboardContainer()
    {
        assertThat(Compose.forContainer("mongodb://localhost:27017/?directConnection=true"))
            .isEqualTo("mongodb://host.docker.internal:27017/?directConnection=true");
        assertThat(Compose.forContainer("mongodb://user:pw@127.0.0.1:27017/")).isEqualTo("mongodb://user:pw@host.docker.internal:27017/");
        assertThat(Compose.forContainer("http://localhost:8983/solr")).isEqualTo("http://host.docker.internal:8983/solr");
        assertThat(Compose.forContainer("mongodb+srv://user:pw@cluster0.example.net/")).isEqualTo("mongodb+srv://user:pw@cluster0.example.net/");
        assertThat(Compose.forContainer("http://localhost.example.com:8983/solr")).isEqualTo("http://localhost.example.com:8983/solr");
    }
}
