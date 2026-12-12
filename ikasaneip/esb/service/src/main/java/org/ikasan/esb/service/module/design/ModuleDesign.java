package org.ikasan.esb.service.module.design;

/**
 * A module design: what the dashboard's module designer saves. It is not a running module, and is never stored as
 * module metadata: it has its own record type, {@link ModuleDesignDao#MODULE_DESIGN}.
 * <p>
 * The design's content is one JSON document, {@link #getJson()}: the module's properties, each flow's drawing, and the
 * module metadata generated from them (see ikasaneip/developer/docs/module-designer/plan.md, "Persistence").
 */
public interface ModuleDesign
{
    /** The record's id, derived from the name: {@link ModuleDesignDao#idFor(String)}. */
    String getId();

    void setId(String id);

    /** The name the design was saved under (not necessarily the name of the module it describes). */
    String getName();

    void setName(String name);

    String getDescription();

    void setDescription(String description);

    /** The design itself, as the module designer writes it. */
    String getJson();

    void setJson(String json);

    /** When the design was last saved, in milliseconds since the epoch. */
    long getTimestamp();

    void setTimestamp(long timestamp);

    /** Who last saved the design. */
    String getModifiedBy();

    void setModifiedBy(String modifiedBy);
}
