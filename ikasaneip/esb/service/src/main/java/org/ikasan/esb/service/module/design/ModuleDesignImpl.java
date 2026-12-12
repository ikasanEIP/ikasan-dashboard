package org.ikasan.esb.service.module.design;

import java.util.Objects;
import java.util.StringJoiner;

/** The plain {@link ModuleDesign}: what both stores read back, and what the dashboard saves. */
public class ModuleDesignImpl implements ModuleDesign
{
    private String id;
    private String name;
    private String description;
    private String json;
    private long timestamp;
    private String modifiedBy;

    @Override
    public String getId()
    {
        return id;
    }

    @Override
    public void setId(String id)
    {
        this.id = id;
    }

    @Override
    public String getName()
    {
        return name;
    }

    @Override
    public void setName(String name)
    {
        this.name = name;
    }

    @Override
    public String getDescription()
    {
        return description;
    }

    @Override
    public void setDescription(String description)
    {
        this.description = description;
    }

    @Override
    public String getJson()
    {
        return json;
    }

    @Override
    public void setJson(String json)
    {
        this.json = json;
    }

    @Override
    public long getTimestamp()
    {
        return timestamp;
    }

    @Override
    public void setTimestamp(long timestamp)
    {
        this.timestamp = timestamp;
    }

    @Override
    public String getModifiedBy()
    {
        return modifiedBy;
    }

    @Override
    public void setModifiedBy(String modifiedBy)
    {
        this.modifiedBy = modifiedBy;
    }

    @Override
    public boolean equals(Object o)
    {
        if (this == o)
        {
            return true;
        }
        if (!(o instanceof ModuleDesignImpl that))
        {
            return false;
        }
        return timestamp == that.timestamp && Objects.equals(id, that.id) && Objects.equals(name, that.name)
            && Objects.equals(description, that.description) && Objects.equals(json, that.json)
            && Objects.equals(modifiedBy, that.modifiedBy);
    }

    @Override
    public int hashCode()
    {
        return Objects.hash(id, name, description, json, timestamp, modifiedBy);
    }

    @Override
    public String toString()
    {
        return new StringJoiner(", ", ModuleDesignImpl.class.getSimpleName() + "[", "]")
            .add("id='" + id + "'")
            .add("name='" + name + "'")
            .add("description='" + description + "'")
            .add("timestamp=" + timestamp)
            .add("modifiedBy='" + modifiedBy + "'")
            .toString();
    }
}
