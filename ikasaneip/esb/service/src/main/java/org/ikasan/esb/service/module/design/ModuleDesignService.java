package org.ikasan.esb.service.module.design;

import java.util.List;

/** The module designer's store of saved designs. */
public interface ModuleDesignService
{
    /** Save a design under its name: its id is set from the name, and replaces any design saved under that name. */
    void save(ModuleDesign design);

    /** The design saved under this name, or null. */
    ModuleDesign findByName(String name);

    /** Designs, by name, from the given offset; at most {@code size} of them. */
    List<ModuleDesign> findAll(int offset, int size);

    /** Remove the design saved under this name; nothing happens if there is none. */
    void deleteByName(String name);
}
