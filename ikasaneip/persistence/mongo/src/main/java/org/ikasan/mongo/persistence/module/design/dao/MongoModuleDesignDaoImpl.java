package org.ikasan.mongo.persistence.module.design.dao;

import org.ikasan.esb.service.module.design.ModuleDesign;
import org.ikasan.esb.service.module.design.ModuleDesignDao;
import org.ikasan.esb.service.module.design.ModuleDesignImpl;
import org.ikasan.mongo.persistence.general.dao.MongoPaging;
import org.ikasan.mongo.persistence.module.design.model.MongoModuleDesign;
import org.ikasan.spec.entity.EntityFields;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.util.List;

/**
 * Module designs in MongoDB. Every read and delete is limited to the design type, so a record of another type that
 * happens to share an id is never read or removed. Reads query the collection, never the Atlas Search index, so a
 * design just saved is found at once.
 */
public class MongoModuleDesignDaoImpl implements ModuleDesignDao
{
    private static final Logger logger = LoggerFactory.getLogger(MongoModuleDesignDaoImpl.class);

    private final MongoTemplate mongoTemplate;

    public MongoModuleDesignDaoImpl(MongoTemplate mongoTemplate)
    {
        this.mongoTemplate = mongoTemplate;
    }

    @Override
    public void save(ModuleDesign design)
    {
        MongoModuleDesign document = new MongoModuleDesign();
        document.setId(design.getId());
        document.setType(MODULE_DESIGN);
        document.setName(design.getName());
        document.setDescription(design.getDescription());
        document.setJson(design.getJson());
        document.setTimestamp(design.getTimestamp());
        document.setModifiedBy(design.getModifiedBy());

        this.mongoTemplate.save(document);
        logger.debug("Saved module design {}", design.getId());
    }

    @Override
    public ModuleDesign findById(String id)
    {
        MongoModuleDesign document = this.mongoTemplate.findOne(byId(id), MongoModuleDesign.class);
        return document == null ? null : convert(document);
    }

    @Override
    public List<ModuleDesign> findAll(int offset, int size)
    {
        Query query = new Query(Criteria.where(EntityFields.TYPE).is(MODULE_DESIGN));
        query.with(Sort.by(Sort.Direction.ASC, EntityFields.MODULE_NAME));

        return MongoPaging.find(this.mongoTemplate, query, offset, size, MongoModuleDesign.class).stream()
            .map(this::convert)
            .toList();
    }

    @Override
    public void delete(String id)
    {
        this.mongoTemplate.remove(byId(id), MongoModuleDesign.class);
        logger.debug("Deleted module design {}", id);
    }

    private static Query byId(String id)
    {
        return new Query(Criteria.where(EntityFields.ID).is(id).and(EntityFields.TYPE).is(MODULE_DESIGN));
    }

    private ModuleDesign convert(MongoModuleDesign document)
    {
        ModuleDesign design = new ModuleDesignImpl();
        design.setId(document.getId());
        design.setName(document.getName());
        design.setDescription(document.getDescription());
        design.setJson(document.getJson());
        design.setTimestamp(document.getTimestamp());
        design.setModifiedBy(document.getModifiedBy());
        return design;
    }
}
