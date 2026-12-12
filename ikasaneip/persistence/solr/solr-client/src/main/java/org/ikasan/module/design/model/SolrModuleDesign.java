package org.ikasan.module.design.model;

import org.apache.solr.client.solrj.beans.Field;
import org.ikasan.spec.entity.EntityFields;

/**
 * A module design as read back from Solr. The fields are the ones the MongoDB store uses, so both hold a design the
 * same way: the name in moduleName, the description in flowName and the design itself in payload.
 */
public class SolrModuleDesign
{
    @Field(EntityFields.ID)
    private String id;

    @Field(EntityFields.MODULE_NAME)
    private String name;

    @Field(EntityFields.FLOW_NAME)
    private String description;

    @Field(EntityFields.PAYLOAD_CONTENT)
    private String json;

    @Field(EntityFields.CREATED_DATE_TIME)
    private Long timestamp;

    @Field(EntityFields.MODIFIED_BY)
    private String modifiedBy;

    public String getId()
    {
        return id;
    }

    public void setId(String id)
    {
        this.id = id;
    }

    public String getName()
    {
        return name;
    }

    public void setName(String name)
    {
        this.name = name;
    }

    public String getDescription()
    {
        return description;
    }

    public void setDescription(String description)
    {
        this.description = description;
    }

    public String getJson()
    {
        return json;
    }

    public void setJson(String json)
    {
        this.json = json;
    }

    public Long getTimestamp()
    {
        return timestamp;
    }

    public void setTimestamp(Long timestamp)
    {
        this.timestamp = timestamp;
    }

    public String getModifiedBy()
    {
        return modifiedBy;
    }

    public void setModifiedBy(String modifiedBy)
    {
        this.modifiedBy = modifiedBy;
    }
}
