package org.ikasan.esb.service.module.design;

import java.util.List;

/**
 * Where module designs are kept. MongoDB and Solr each implement it, and must behave the same.
 * <p>
 * Designs share the store (the one collection, or the one core) with every other kind of record, and ids are unique
 * across all of them. A design's id is therefore its name with {@link #ID_SUFFIX} added ({@link #idFor(String)}), so it
 * can never be the id of a module's metadata or a business stream of the same name.
 */
public interface ModuleDesignDao
{
    /** The record type of module designs. */
    String MODULE_DESIGN = "moduleDesign";

    /** What is added to a design's name to make its id. */
    String ID_SUFFIX = "-" + MODULE_DESIGN;

    /** The id of the design saved under this name. */
    static String idFor(String name)
    {
        if (name == null || name.isBlank())
        {
            throw new IllegalArgumentException("A module design needs a name");
        }
        return name + ID_SUFFIX;
    }

    /** Save a design, replacing the one with the same id. */
    void save(ModuleDesign design);

    /** The design with this id, or null. */
    ModuleDesign findById(String id);

    /** Designs, by name, from the given offset; at most {@code size} of them. */
    List<ModuleDesign> findAll(int offset, int size);

    /** Remove the design with this id; nothing happens if there is none. Other records with the same id stay. */
    void delete(String id);
}
