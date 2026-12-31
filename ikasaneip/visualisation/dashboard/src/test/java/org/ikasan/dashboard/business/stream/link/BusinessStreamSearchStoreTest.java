package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.link.FoundStreams.FoundStream;
import org.ikasan.dashboard.business.stream.link.TestModules.Store;
import org.ikasan.dashboard.ui.UITest;
import org.ikasan.spec.metadata.model.BusinessStreamMetaData;
import org.ikasan.spec.metadata.service.BusinessStreamMetaDataService;
import org.junit.After;
import org.junit.Assert;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

import java.util.List;
import java.util.stream.IntStream;

import static org.ikasan.dashboard.business.stream.link.TestStreams.channel;

/**
 * The search with the services as the dashboard has them, and the datastore of the suite.
 */
public class BusinessStreamSearchStoreTest extends UITest
{
    private static final StreamAccess ALL = new StreamAccess(true, module -> true);
    private static final int MANY = 2 * BusinessStreamSearchService.STREAMS_AT_A_TIME + 1;

    /** The one that the views and dialogs are given. */
    @Autowired
    private BusinessStreamMetaDataService<BusinessStreamMetaData> service;

    /** Without telling the search, as another dashboard does. */
    @Autowired
    @Qualifier("businessStreamMetaDataService")
    private BusinessStreamMetaDataService<BusinessStreamMetaData> stored;

    @Autowired
    private BusinessStreamSearchService searchService;

    @Override
    public void setup_expectations()
    {
    }

    @After
    public void removeStreams()
    {
        this.service.delete("Search test");
        IntStream.range(0, MANY).forEach(i -> this.service.delete("Search test " + i));
    }

    @Test
    public void a_stream_that_the_dashboard_saves_or_deletes_is_found_as_it_is_now()
    {
        this.searchService.refresh();

        this.service.save(TestStreams.stream(Store.MONGO, "Search test", channel("evening.post")));
        Assert.assertEquals(List.of("Search test"), this.find("evening"));

        this.service.save(TestStreams.stream(Store.MONGO, "Search test", channel("morning.post")));
        Assert.assertEquals(List.of(), this.find("evening"));
        Assert.assertEquals(List.of("Search test"), this.find("morning"));

        this.service.delete("Search test");
        Assert.assertEquals(List.of(), this.find("morning"));
    }

    @Test
    public void all_streams_in_the_store_are_read()
    {
        IntStream.range(0, MANY).forEach(i -> this.stored.save(TestStreams.stream(Store.MONGO, "Search test " + i, channel("evening.post"))));

        this.searchService.refresh();

        Assert.assertEquals(MANY, this.find("evening").size());
        FoundStreams page = this.searchService.find("evening", ALL, 50, 50);
        Assert.assertEquals(1, page.streams().size());
        Assert.assertEquals(MANY, page.total());
        // without a text the store is asked
        Assert.assertEquals(this.stored.find(null, 0, 0).getTotalNumberOfResults(), this.searchService.find("", ALL, 0, 0).total());
        Assert.assertEquals(10, this.searchService.find("", ALL, 5, 10).streams().size());
    }

    private List<String> find(String text)
    {
        return this.searchService.find(text, ALL, 0, 1000).streams().stream().map(FoundStream::name).toList();
    }
}
