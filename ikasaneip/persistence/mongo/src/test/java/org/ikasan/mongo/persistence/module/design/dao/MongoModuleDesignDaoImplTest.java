package org.ikasan.mongo.persistence.module.design.dao;

import org.bson.Document;
import org.ikasan.esb.service.module.design.ModuleDesign;
import org.ikasan.esb.service.module.design.ModuleDesignDao;
import org.ikasan.esb.service.module.design.ModuleDesignImpl;
import org.ikasan.mongo.persistence.MongoPersistenceAutoConfiguration;
import org.ikasan.mongo.persistence.MongoPersistenceTestAutoConfiguration;
import org.ikasan.mongo.persistence.general.model.MongoConstants;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

/**
 * Module designs in MongoDB: saved, found, replaced and removed by id, and kept apart from records of other types in
 * the same collection. SolrModuleDesignDaoImplTest asserts the same of the Solr store.
 */
@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(classes = {MongoPersistenceAutoConfiguration.class, MongoPersistenceTestAutoConfiguration.class})
public class MongoModuleDesignDaoImplTest
{
    public static MongoDBContainer mongoDBContainer;

    @BeforeClass
    public static void startContainer()
    {
        mongoDBContainer = new MongoDBContainer(DockerImageName.parse("mongo:7.0"));
        mongoDBContainer.start();
    }

    @AfterClass
    public static void stopContainer()
    {
        if (mongoDBContainer != null)
        {
            mongoDBContainer.stop();
        }
    }

    @DynamicPropertySource
    static void setProperties(DynamicPropertyRegistry registry)
    {
        registry.add("mongodb.uri", mongoDBContainer::getReplicaSetUrl);
    }

    @Autowired
    private MongoTemplate mongoTemplate;

    @Autowired
    private ModuleDesignDao dao;

    @After
    public void tearDown()
    {
        mongoTemplate.getCollection(MongoConstants.IKASAN_COLLECTION_NAME).deleteMany(new Document());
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
    public void the_wired_dao_is_the_mongo_one()
    {
        assertEquals(MongoModuleDesignDaoImpl.class, dao.getClass());
    }

    @Test
    public void a_saved_design_is_found_by_its_id_with_every_field()
    {
        ModuleDesign saved = design("orders", "Order handling", "{\"formatVersion\":1}");
        dao.save(saved);

        ModuleDesign found = dao.findById("orders-moduleDesign");

        assertEquals(saved, found);
    }

    @Test
    public void a_design_is_stored_in_the_shared_fields_with_its_own_type()
    {
        dao.save(design("orders", "Order handling", "{}"));

        Document stored = mongoTemplate.getCollection(MongoConstants.IKASAN_COLLECTION_NAME)
            .find(new Document("_id", "orders-moduleDesign")).first();

        assertNotNull(stored);
        assertEquals("moduleDesign", stored.getString("type"));
        assertEquals("orders", stored.getString("moduleName"));
        assertEquals("Order handling", stored.getString("flowName"));
        assertEquals("{}", stored.getString("payload"));
        assertEquals("admin", stored.getString("modifiedBy"));
    }

    @Test
    public void saving_under_the_same_id_replaces_the_design()
    {
        dao.save(design("orders", "first", "{\"v\":1}"));
        dao.save(design("orders", "second", "{\"v\":2}"));

        List<ModuleDesign> all = dao.findAll(0, 10);

        assertEquals(1, all.size());
        assertEquals("second", all.get(0).getDescription());
        assertEquals("{\"v\":2}", all.get(0).getJson());
    }

    @Test
    public void find_all_lists_designs_by_name_a_page_at_a_time()
    {
        dao.save(design("charlie", "c", "{}"));
        dao.save(design("alpha", "a", "{}"));
        dao.save(design("bravo", "b", "{}"));

        assertEquals(List.of("alpha", "bravo", "charlie"), dao.findAll(0, 10).stream().map(ModuleDesign::getName).toList());
        assertEquals(List.of("bravo"), dao.findAll(1, 1).stream().map(ModuleDesign::getName).toList());
    }

    @Test
    public void a_deleted_design_is_gone()
    {
        dao.save(design("orders", "Order handling", "{}"));

        dao.delete("orders-moduleDesign");

        assertNull(dao.findById("orders-moduleDesign"));
        assertEquals(0, dao.findAll(0, 10).size());
    }

    @Test
    public void module_metadata_of_the_same_name_is_neither_listed_nor_removed()
    {
        mongoTemplate.getCollection(MongoConstants.IKASAN_COLLECTION_NAME)
            .insertOne(new Document("_id", "orders").append("type", "moduleMetaData").append("moduleMetadataJson", "{}"));
        dao.save(design("orders", "Order handling", "{}"));

        assertEquals(List.of("orders"), dao.findAll(0, 10).stream().map(ModuleDesign::getName).toList());
        assertNull(dao.findById("orders"));

        dao.delete("orders");
        dao.delete("orders-moduleDesign");

        assertNotNull(mongoTemplate.getCollection(MongoConstants.IKASAN_COLLECTION_NAME)
            .find(new Document("_id", "orders").append("type", "moduleMetaData")).first());
    }
}
