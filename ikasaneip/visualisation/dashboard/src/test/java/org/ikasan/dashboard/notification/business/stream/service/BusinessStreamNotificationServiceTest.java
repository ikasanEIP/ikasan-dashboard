package org.ikasan.dashboard.notification.business.stream.service;

import org.apache.commons.io.IOUtils;
import org.apache.solr.SolrTestCaseJ4;
import org.apache.solr.client.solrj.SolrServerException;
import org.apache.solr.client.solrj.embedded.EmbeddedSolrServer;
import org.apache.solr.client.solrj.request.CoreAdminRequest;
import org.apache.solr.common.SolrInputDocument;
import org.apache.solr.core.NodeConfig;
import org.ikasan.business.stream.metadata.dao.SolrBusinessStreamMetadataDaoImpl;
import org.ikasan.dashboard.notification.business.stream.model.BusinessStreamExclusions;
import org.ikasan.esb.service.business.stream.metadata.BusinessStreamMetaDataServiceImpl;
import org.ikasan.solr.dao.SolrGeneralDao;
import org.ikasan.solr.dao.SolrGeneralDaoImpl;
import org.ikasan.solr.service.SolrGeneralServiceImpl;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.ikasan.spec.metadata.model.BusinessStreamMetaData;
import org.ikasan.spec.metadata.service.BusinessStreamMetaDataService;
import org.ikasan.spec.search.model.IkasanDocumentSearchResults;
import org.ikasan.spec.search.service.ESBSearchService;
import org.mockito.Mockito;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;
import java.util.Set;

public class BusinessStreamNotificationServiceTest extends SolrTestCaseJ4 {

    public static final String LEGACY_BUSINESS_STREAM_PAYLOAD = "/data/graph/wriggle3.json";
    public static final String NEW_BUSINESS_STREAM_PAYLOAD = "/data/businessStream/sample-business-stream.json";

    private SolrGeneralDao dao;

    private NodeConfig config;

    private Path tmppath;

    @Before
    public void setup()
    {
        tmppath = createTempDir();
        config = new NodeConfig.NodeConfigBuilder("testnode", tmppath)
            .setConfigSetBaseDirectory(Paths.get(TEST_HOME()).resolve("configsets").toString()).build();
    }

    @After
    public void teardown() throws IOException
    {
        FileSystemUtils.deleteRecursively(tmppath);
    }

    private void init(EmbeddedSolrServer server) throws IOException, SolrServerException
    {
        CoreAdminRequest.Create createRequest = new CoreAdminRequest.Create();
        createRequest.setCoreName("ikasan");
        createRequest.setConfigSet("minimal");
        server.request(createRequest);

        dao = new SolrGeneralDaoImpl();
        dao.setSolrClient(server);
    }

    @Test
    @DirtiesContext
    public void test_business_stream_no_exclusions_legacy() throws Exception {


        try (EmbeddedSolrServer server = new EmbeddedSolrServer(config, "ikasan"))
        {
            init(server);

            this.initialiseDataBusinessStream(server, LEGACY_BUSINESS_STREAM_PAYLOAD);

            BusinessStreamNotificationService businessStreamNotificationService = this.initialiseService(server);
            Optional<BusinessStreamExclusions> businessStreamExclusions
                = businessStreamNotificationService.getBusinessStreamExclusions("wriggle", 0L, 100);

            Assert.assertFalse("Business Stream Exclusions not found!", businessStreamExclusions.isPresent());
        }
    }

    @Test
    @DirtiesContext
    public void test_business_stream_no_exclusions() throws Exception {


        try (EmbeddedSolrServer server = new EmbeddedSolrServer(config, "ikasan"))
        {
            init(server);

            this.initialiseDataBusinessStream(server, NEW_BUSINESS_STREAM_PAYLOAD);

            BusinessStreamNotificationService businessStreamNotificationService = this.initialiseService(server);
            Optional<BusinessStreamExclusions> businessStreamExclusions
                = businessStreamNotificationService.getBusinessStreamExclusions("wriggle", 0L, 100);

            Assert.assertFalse("Business Stream Exclusions not found!", businessStreamExclusions.isPresent());
        }
    }

    @Test
    @DirtiesContext
    public void test_business_stream_exclusions() throws Exception {

        try (EmbeddedSolrServer server = new EmbeddedSolrServer(config, "ikasan"))
        {
            init(server);

            this.initialiseDataBusinessStream(server, NEW_BUSINESS_STREAM_PAYLOAD);
            this.initialiseDataExclusionsAndErrors(server, "murex-position", "FX Position Producer Flow");

            BusinessStreamNotificationService businessStreamNotificationService = this.initialiseService(server);
            Optional<BusinessStreamExclusions> businessStreamExclusions
                = businessStreamNotificationService.getBusinessStreamExclusions("wriggle", 0L, 100);

            Assert.assertTrue("Business Stream Exclusions found!", businessStreamExclusions.isPresent());
            Assert.assertEquals("Exclusions found!", 1
                , businessStreamExclusions.get().getBusinessStreamExclusions().size());
        }
    }

    @Test
    @DirtiesContext
    public void test_business_stream_exclusions_legacy() throws Exception {

        try (EmbeddedSolrServer server = new EmbeddedSolrServer(config, "ikasan"))
        {
            init(server);

            this.initialiseDataBusinessStream(server, LEGACY_BUSINESS_STREAM_PAYLOAD);
            this.initialiseDataExclusionsAndErrors(server, "wriggle-im", "Wriggle Customer HTTP Request Flow");

            BusinessStreamNotificationService businessStreamNotificationService = this.initialiseService(server);
            Optional<BusinessStreamExclusions> businessStreamExclusions
                = businessStreamNotificationService.getBusinessStreamExclusions("wriggle", 0L, 100);

            Assert.assertTrue("Business Stream Exclusions found!", businessStreamExclusions.isPresent());
            Assert.assertEquals("Exclusions found!", 1
                , businessStreamExclusions.get().getBusinessStreamExclusions().size());
        }
    }

    @Test
    @DirtiesContext
    public void test_business_stream_exclusion_no_error() throws Exception {

        try (EmbeddedSolrServer server = new EmbeddedSolrServer(config, "ikasan"))
        {
            init(server);

            this.initialiseDataBusinessStream(server, NEW_BUSINESS_STREAM_PAYLOAD);
            this.initialiseDataExclusionNoError(server, "murex-position", "FX Position Producer Flow");

            BusinessStreamNotificationService businessStreamNotificationService = this.initialiseService(server);
            Optional<BusinessStreamExclusions> businessStreamExclusions
                = businessStreamNotificationService.getBusinessStreamExclusions("wriggle", 0L, 100);

            Assert.assertTrue("Business Stream Exclusions found!", businessStreamExclusions.isPresent());
            Assert.assertEquals("Exclusions found!", 1, businessStreamExclusions.get().getBusinessStreamExclusions().size());
        }
    }

    @Test
    @DirtiesContext
    public void test_business_stream_exclusion_no_error_legacy() throws Exception {

        try (EmbeddedSolrServer server = new EmbeddedSolrServer(config, "ikasan"))
        {
            init(server);

            this.initialiseDataBusinessStream(server, LEGACY_BUSINESS_STREAM_PAYLOAD);
            this.initialiseDataExclusionNoError(server, "wriggle-im", "Wriggle Customer HTTP Request Flow");

            BusinessStreamNotificationService businessStreamNotificationService = this.initialiseService(server);
            Optional<BusinessStreamExclusions> businessStreamExclusions
                = businessStreamNotificationService.getBusinessStreamExclusions("wriggle", 0L, 100);

            Assert.assertTrue("Business Stream Exclusions found!", businessStreamExclusions.isPresent());
            Assert.assertEquals("Exclusions found!", 1, businessStreamExclusions.get().getBusinessStreamExclusions().size());
        }
    }

    @Test
    @DirtiesContext
    public void test_no_business_stream_found() throws Exception {


        try (EmbeddedSolrServer server = new EmbeddedSolrServer(config, "ikasan"))
        {
            init(server);

            this.initialiseDataBusinessStream(server, NEW_BUSINESS_STREAM_PAYLOAD);

            BusinessStreamNotificationService businessStreamNotificationService = this.initialiseService(server);
            Optional<BusinessStreamExclusions> businessStreamExclusions = businessStreamNotificationService
                .getBusinessStreamExclusions("bad business stream", 0L, 100);

            Assert.assertFalse("Business Stream Exclusions not found!", businessStreamExclusions.isPresent());
        }
    }

    /** What is before the first dot is the module, and all of the rest is the flow. */
    @Test
    public void test_flow_with_colons_in_its_name() {
        BusinessStreamMetaDataService businessStreamMetaDataService = Mockito.mock(BusinessStreamMetaDataService.class);
        ESBSearchService esbSearchService = Mockito.mock(ESBSearchService.class);
        BusinessStreamMetaData businessStream = Mockito.mock(BusinessStreamMetaData.class);
        Mockito.when(businessStream.getJson()).thenReturn("[{\"type\": \"draw2d.shape.basic.Image\","
            + " \"id\": \"FLOW:bs-orders.Orders: in v1.2:fd6c41cf-52c2-496a-9f02-16695c6b73f9\"}]");
        Mockito.when(businessStreamMetaDataService.findById("orders")).thenReturn(businessStream);
        Mockito.when(esbSearchService.search(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyLong(), Mockito.anyLong()
            , Mockito.anyInt(), Mockito.any(), Mockito.anyBoolean(), Mockito.any(), Mockito.any()))
            .thenReturn(Mockito.mock(IkasanDocumentSearchResults.class));

        new BusinessStreamNotificationService(businessStreamMetaDataService, esbSearchService)
            .getBusinessStreamExclusions("orders", 0L, 100);

        Mockito.verify(esbSearchService).search(Mockito.eq(Set.of("bs-orders")), Mockito.eq(Set.of("Orders: in v1.2")), Mockito.any()
            , Mockito.anyLong(), Mockito.anyLong(), Mockito.anyInt(), Mockito.any(), Mockito.anyBoolean(), Mockito.any(), Mockito.any());
    }

    private BusinessStreamNotificationService initialiseService(EmbeddedSolrServer server) {
        SolrGeneralDaoImpl solrGeneralDao = new SolrGeneralDaoImpl();
        solrGeneralDao.setSolrClient(server);

        SolrBusinessStreamMetadataDaoImpl solrBusinessStreamMetadataDao = new SolrBusinessStreamMetadataDaoImpl();
        solrBusinessStreamMetadataDao.setSolrClient(server);

        SolrBusinessStreamMetadataDaoImpl solrErrorReportingServiceDao = new SolrBusinessStreamMetadataDaoImpl();
        solrErrorReportingServiceDao.setSolrClient(server);

        SolrGeneralServiceImpl solrGeneralService = new SolrGeneralServiceImpl(solrGeneralDao);
        BusinessStreamMetaDataServiceImpl solrBusinessStreamMetaDataService
            = new BusinessStreamMetaDataServiceImpl(solrBusinessStreamMetadataDao);

        return new BusinessStreamNotificationService(solrBusinessStreamMetaDataService,
            solrGeneralService);
    }

    private void initialiseDataBusinessStream(EmbeddedSolrServer server, String filePath) throws IOException, SolrServerException {
        SolrInputDocument doc = new SolrInputDocument();
        doc.addField("id", "wriggle");
        doc.addField("type", "businessStreamMetaData");
        doc.addField("moduleName", "wriggle");
        doc.addField("payload", this.loadDataFile(filePath));
        doc.addField("expiry", System.currentTimeMillis() + 10000000l);
        server.add("ikasan", doc);
        server.commit();
    }

    private void initialiseDataExclusionsAndErrors(EmbeddedSolrServer server, String moduleName, String flowName) throws IOException, SolrServerException {
        SolrInputDocument doc = new SolrInputDocument();
        doc.addField("id", "error-1");
        doc.addField("type", "error");
        doc.addField("moduleName", moduleName);
        doc.addField("errorUri", "1234");
        doc.addField("flowName", flowName);
        doc.addField("payload", "this is the error payload");
        doc.addField("expiry", System.currentTimeMillis() + 10000000l);
        doc.addField("timestamp", System.currentTimeMillis() - 10000000l);
        server.add("ikasan", doc);

        doc = new SolrInputDocument();
        doc.addField("id", "1234");
        doc.addField("type", "exclusion");
        doc.addField("moduleName", moduleName);
        doc.addField("flowName", flowName);
        doc.addField("payload", "this is the exclusion payload");
        doc.addField("expiry", System.currentTimeMillis() + 10000000l);
        doc.addField("timestamp", System.currentTimeMillis() - 10000000l);
        server.add("ikasan", doc);

        server.commit();
    }

    private void initialiseDataExclusionNoError(EmbeddedSolrServer server, String moduleName, String flowName) throws IOException, SolrServerException {
        SolrInputDocument doc = new SolrInputDocument();
        doc.addField("id", "exclusion-1");
        doc.addField("type", "exclusion");
        doc.addField("moduleName", moduleName);
        doc.addField("flowName", flowName);
        doc.addField("payload", "this is the exclusion payload");
        doc.addField("expiry", System.currentTimeMillis() + 10000000l);
        doc.addField("timestamp", System.currentTimeMillis() - 10000000l);
        server.add("ikasan", doc);

        server.commit();
    }


    protected String loadDataFile(String fileName) throws IOException
    {
        String contentToSend = IOUtils.toString(loadDataFileStream(fileName), "UTF-8");

        return contentToSend;
    }

    protected InputStream loadDataFileStream(String fileName) throws IOException
    {
        return getClass().getResourceAsStream(fileName);
    }

    public static String TEST_HOME() {
        return getFile("solr/ikasan").getParent();
    }

    public static Path TEST_PATH() {
        return getFile("solr/ikasan").getParentFile().toPath();
    }
}
