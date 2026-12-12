package org.ikasan.module.design.dao;

import org.apache.solr.SolrTestCaseJ4;
import org.apache.solr.client.solrj.SolrQuery;
import org.apache.solr.client.solrj.SolrServerException;
import org.apache.solr.client.solrj.embedded.EmbeddedSolrServer;
import org.apache.solr.client.solrj.request.CoreAdminRequest;
import org.apache.solr.common.SolrDocument;
import org.apache.solr.common.SolrInputDocument;
import org.apache.solr.core.NodeConfig;
import org.ikasan.esb.service.module.design.ModuleDesign;
import org.ikasan.esb.service.module.design.ModuleDesignDao;
import org.ikasan.esb.service.module.design.ModuleDesignImpl;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Paths;
import java.util.List;

/**
 * Module designs in Solr: saved, found, replaced and removed by id, and kept apart from records of other types in the
 * same core. MongoModuleDesignDaoImplTest asserts the same of the MongoDB store.
 */
public class SolrModuleDesignDaoImplTest extends SolrTestCaseJ4
{
    private SolrModuleDesignDaoImpl dao;

    private NodeConfig config;

    @Before
    public void setup()
    {
        config = new NodeConfig.NodeConfigBuilder("testnode", createTempDir())
            .setConfigSetBaseDirectory(Paths.get(TEST_HOME()).resolve("configsets").toString()).build();
    }

    private void init(EmbeddedSolrServer server) throws IOException, SolrServerException
    {
        CoreAdminRequest.Create createRequest = new CoreAdminRequest.Create();
        createRequest.setCoreName("ikasan");
        createRequest.setConfigSet("minimal");
        server.request(createRequest);

        dao = new SolrModuleDesignDaoImpl();
        dao.setSolrClient(server);
        dao.setDaysToKeep(0);
    }

    private static ModuleDesign design(String name, String description, String json)
    {
        ModuleDesign design = new ModuleDesignImpl();
        design.setId(ModuleDesignDao.idFor(name));
        design.setName(name);
        design.setDescription(description);
        design.setJson(json);
        design.setTimestamp(1765370000000L);
        design.setModifiedBy("admin");
        return design;
    }

    @Test
    public void a_saved_design_is_found_by_its_id_with_every_field() throws Exception
    {
        try (EmbeddedSolrServer server = new EmbeddedSolrServer(config, "ikasan"))
        {
            init(server);
            ModuleDesign saved = design("orders", "Order handling", "{\"formatVersion\":1}");
            dao.save(saved);

            assertEquals(saved, dao.findById("orders-moduleDesign"));
        }
    }

    @Test
    public void a_design_is_stored_in_the_shared_fields_with_its_own_type_and_never_expires() throws Exception
    {
        try (EmbeddedSolrServer server = new EmbeddedSolrServer(config, "ikasan"))
        {
            init(server);
            dao.save(design("orders", "Order handling", "{}"));

            SolrDocument stored = server.query("ikasan", new SolrQuery("id:\"orders-moduleDesign\"")).getResults().get(0);

            assertEquals("moduleDesign", first(stored.getFieldValue("type")));
            assertEquals("orders", first(stored.getFieldValue("moduleName")));
            assertEquals("Order handling", first(stored.getFieldValue("flowName")));
            assertEquals("{}", first(stored.getFieldValue("payload")));
            assertEquals("admin", first(stored.getFieldValue("modifiedBy")));
            assertEquals(-1L, ((Number) first(stored.getFieldValue("expiry"))).longValue());
        }
    }

    @Test
    public void saving_under_the_same_id_replaces_the_design() throws Exception
    {
        try (EmbeddedSolrServer server = new EmbeddedSolrServer(config, "ikasan"))
        {
            init(server);
            dao.save(design("orders", "first", "{\"v\":1}"));
            dao.save(design("orders", "second", "{\"v\":2}"));

            List<ModuleDesign> all = dao.findAll(0, 10);

            assertEquals(1, all.size());
            assertEquals("second", all.get(0).getDescription());
            assertEquals("{\"v\":2}", all.get(0).getJson());
        }
    }

    @Test
    public void find_all_lists_designs_by_name_a_page_at_a_time() throws Exception
    {
        try (EmbeddedSolrServer server = new EmbeddedSolrServer(config, "ikasan"))
        {
            init(server);
            dao.save(design("charlie", "c", "{}"));
            dao.save(design("alpha", "a", "{}"));
            dao.save(design("bravo", "b", "{}"));

            assertEquals(List.of("alpha", "bravo", "charlie"), dao.findAll(0, 10).stream().map(ModuleDesign::getName).toList());
            assertEquals(List.of("bravo"), dao.findAll(1, 1).stream().map(ModuleDesign::getName).toList());
        }
    }

    @Test
    public void a_deleted_design_is_gone() throws Exception
    {
        try (EmbeddedSolrServer server = new EmbeddedSolrServer(config, "ikasan"))
        {
            init(server);
            dao.save(design("orders", "Order handling", "{}"));

            dao.delete("orders-moduleDesign");

            assertNull(dao.findById("orders-moduleDesign"));
            assertEquals(0, dao.findAll(0, 10).size());
        }
    }

    @Test
    public void module_metadata_of_the_same_name_is_neither_listed_nor_removed() throws Exception
    {
        try (EmbeddedSolrServer server = new EmbeddedSolrServer(config, "ikasan"))
        {
            init(server);
            SolrInputDocument module = new SolrInputDocument();
            module.addField("id", "orders");
            module.addField("type", "moduleMetaData");
            module.addField("payload", "{}");
            server.add("ikasan", module);
            server.commit("ikasan");
            dao.save(design("orders", "Order handling", "{}"));

            assertEquals(List.of("orders"), dao.findAll(0, 10).stream().map(ModuleDesign::getName).toList());
            assertNull(dao.findById("orders"));

            dao.delete("orders");
            dao.delete("orders-moduleDesign");

            assertEquals(1, server.query("ikasan", new SolrQuery("id:\"orders\" AND type:\"moduleMetaData\""))
                .getResults().getNumFound());
        }
    }

    /** The test Solr home under src/test/resources/solr, as the other Solr DAO tests use. */
    public static String TEST_HOME()
    {
        return getFile("solr/ikasan").getParent();
    }

    private static Object first(Object value)
    {
        return value instanceof List<?> list ? list.get(0) : value;
    }
}
