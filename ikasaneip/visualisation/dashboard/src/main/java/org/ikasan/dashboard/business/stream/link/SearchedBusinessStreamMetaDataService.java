package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.ConditionalOnBusinessStreams;
import org.ikasan.spec.metadata.BusinessStreamMetadataSearchResults;
import org.ikasan.spec.metadata.model.BusinessStreamMetaData;
import org.ikasan.spec.metadata.model.ModuleMetaData;
import org.ikasan.spec.metadata.service.BusinessStreamMetaDataService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * The business streams in the store, for all of the dashboard: a stream that is saved or deleted through it is told to the
 * {@link BusinessStreamSearchService}, so that users find it as it is now. When business streams are not active there is no
 * search to tell, and the store is used as it is.
 */
@Service
@Primary
@ConditionalOnBusinessStreams
public class SearchedBusinessStreamMetaDataService implements BusinessStreamMetaDataService<BusinessStreamMetaData>
{
    private final BusinessStreamMetaDataService<BusinessStreamMetaData> stored;
    private final BusinessStreamSearchService searchService;

    public SearchedBusinessStreamMetaDataService(@Qualifier("businessStreamMetaDataService") BusinessStreamMetaDataService<BusinessStreamMetaData> stored,
                                                 BusinessStreamSearchService searchService)
    {
        this.stored = stored;
        this.searchService = searchService;
    }

    @Override
    public void save(BusinessStreamMetaData stream)
    {
        this.stored.save(stream);
        this.searchService.saved(stream);
    }

    @Override
    public void delete(String id)
    {
        this.stored.delete(id);
        this.searchService.deleted(id);
    }

    @Override
    public BusinessStreamMetaData findById(String id)
    {
        return this.stored.findById(id);
    }

    @Override
    public List<BusinessStreamMetaData> findAll(Integer startOffset, Integer resultSize)
    {
        return this.stored.findAll(startOffset, resultSize);
    }

    @Override
    public BusinessStreamMetadataSearchResults find(List<String> businessStreamNames, Integer startOffset, Integer resultSize)
    {
        return this.stored.find(businessStreamNames, startOffset, resultSize);
    }

    @Override
    public List<BusinessStreamMetaData> findBusinessStreamsContainingFlow(String moduleName, String flowName, int offset, int limit)
    {
        return this.stored.findBusinessStreamsContainingFlow(moduleName, flowName, offset, limit);
    }

    @Override
    public BusinessStreamMetadataSearchResults findBusinessStreamsForModules(String filter, List<ModuleMetaData> modules, int offset, int limit)
    {
        return this.stored.findBusinessStreamsForModules(filter, modules, offset, limit);
    }
}
