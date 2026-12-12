package org.ikasan.esb.service.module.design;

import java.util.List;

/** {@link ModuleDesignService} over a {@link ModuleDesignDao}: designs are kept under ids made from their names. */
public class ModuleDesignServiceImpl implements ModuleDesignService
{
    private final ModuleDesignDao dao;

    public ModuleDesignServiceImpl(ModuleDesignDao dao)
    {
        if (dao == null)
        {
            throw new IllegalArgumentException("dao cannot be null");
        }
        this.dao = dao;
    }

    @Override
    public void save(ModuleDesign design)
    {
        design.setId(ModuleDesignDao.idFor(design.getName()));
        this.dao.save(design);
    }

    @Override
    public ModuleDesign findByName(String name)
    {
        return this.dao.findById(ModuleDesignDao.idFor(name));
    }

    @Override
    public List<ModuleDesign> findAll(int offset, int size)
    {
        return this.dao.findAll(offset, size);
    }

    @Override
    public void deleteByName(String name)
    {
        this.dao.delete(ModuleDesignDao.idFor(name));
    }
}
