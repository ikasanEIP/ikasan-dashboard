package org.ikasan.module.design.dao;

import org.apache.solr.client.solrj.SolrQuery;
import org.apache.solr.client.solrj.SolrRequest;
import org.apache.solr.client.solrj.request.QueryRequest;
import org.apache.solr.client.solrj.response.QueryResponse;
import org.apache.solr.common.SolrInputDocument;
import org.ikasan.esb.service.module.design.ModuleDesign;
import org.ikasan.esb.service.module.design.ModuleDesignDao;
import org.ikasan.esb.service.module.design.ModuleDesignImpl;
import org.ikasan.module.design.model.SolrModuleDesign;
import org.ikasan.spec.solr.SolrConstants;
import org.ikasan.spec.solr.SolrDaoBase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

import static org.ikasan.spec.entity.EntityFields.*;

/**
 * Module designs in Solr. Every read and delete is limited to the design type, so a record of another type that
 * happens to share an id is never read or removed. Designs never expire.
 */
public class SolrModuleDesignDaoImpl extends SolrDaoBase<ModuleDesign> implements ModuleDesignDao
{
    private static final Logger logger = LoggerFactory.getLogger(SolrModuleDesignDaoImpl.class);

    @Override
    protected SolrInputDocument convertEntityToSolrInputDocument(Long expiry, ModuleDesign design)
    {
        SolrInputDocument document = new SolrInputDocument();
        document.addField(ID, design.getId());
        document.addField(TYPE, MODULE_DESIGN);
        document.addField(MODULE_NAME, design.getName());
        document.addField(FLOW_NAME, design.getDescription());
        document.addField(PAYLOAD_CONTENT, design.getJson());
        document.addField(CREATED_DATE_TIME, design.getTimestamp());
        document.addField(MODIFIED_BY, design.getModifiedBy());
        // a design is kept until it is deleted, whatever the store's retention
        document.addField(EXPIRY, DO_NOT_EXPIRE);
        return document;
    }

    @Override
    public ModuleDesign findById(String id)
    {
        // a quoted phrase: only its quotes and backslashes need escaping
        String phrase = id.replace("\\", "\\\\").replace("\"", "\\\"");
        SolrQuery query = new SolrQuery(typeQuery() + AND + ID + COLON + "\"" + phrase + "\"");
        List<SolrModuleDesign> found = query(query);
        return found.isEmpty() ? null : convert(found.get(0));
    }

    @Override
    public List<ModuleDesign> findAll(int offset, int size)
    {
        SolrQuery query = new SolrQuery(typeQuery());
        query.setStart(offset);
        query.setRows(size);
        query.setSort(MODULE_NAME, SolrQuery.ORDER.asc);
        return query(query).stream().map(this::convert).toList();
    }

    @Override
    public void delete(String id)
    {
        this.removeById(MODULE_DESIGN, id);
        logger.debug("Deleted module design {}", id);
    }

    private static String typeQuery()
    {
        return TYPE + COLON + "\"" + MODULE_DESIGN + "\"";
    }

    private List<SolrModuleDesign> query(SolrQuery query)
    {
        try
        {
            QueryRequest request = new QueryRequest(query, SolrRequest.METHOD.POST);
            request.setBasicAuthCredentials(this.solrUsername, this.solrPassword);
            QueryResponse response = request.process(this.solrClient, SolrConstants.CORE);
            return response.getBeans(SolrModuleDesign.class);
        }
        catch (Exception e)
        {
            String message = "Error reading module designs with query [" + query + "] from the ikasan solr index!";
            logger.error(message, e);
            throw new RuntimeException(message, e);
        }
    }

    private ModuleDesign convert(SolrModuleDesign document)
    {
        ModuleDesign design = new ModuleDesignImpl();
        design.setId(document.getId());
        design.setName(document.getName());
        design.setDescription(document.getDescription());
        design.setJson(document.getJson());
        design.setTimestamp(document.getTimestamp() == null ? 0L : document.getTimestamp());
        design.setModifiedBy(document.getModifiedBy());
        return design;
    }
}
