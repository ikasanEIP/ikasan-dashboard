package org.ikasan.dashboard.business.stream.link;

import org.ikasan.spec.metadata.model.BusinessStreamMetaData;
import org.ikasan.spec.metadata.service.BusinessStreamMetaDataService;
import org.junit.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * That the search is told what is saved and deleted.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
public class SearchedBusinessStreamMetaDataServiceTest
{
    private final BusinessStreamMetaDataService<BusinessStreamMetaData> stored = Mockito.mock(BusinessStreamMetaDataService.class);
    private final BusinessStreamSearchService searchService = Mockito.mock(BusinessStreamSearchService.class);
    private final SearchedBusinessStreamMetaDataService service = new SearchedBusinessStreamMetaDataService(stored, searchService);
    private final BusinessStreamMetaData stream = Mockito.mock(BusinessStreamMetaData.class);

    @Test
    public void theSearchIsToldOnceAStreamIsStored()
    {
        InOrder order = Mockito.inOrder(stored, searchService);

        service.save(stream);
        order.verify(stored).save(stream);
        order.verify(searchService).saved(stream);

        service.delete("S");
        order.verify(stored).delete("S");
        order.verify(searchService).deleted("S");
    }

    @Test
    public void theSearchIsNotToldWhatIsNotStored()
    {
        Mockito.doThrow(new IllegalStateException("no datastore")).when(stored).save(stream);
        Mockito.doThrow(new IllegalStateException("no datastore")).when(stored).delete("S");

        assertThrows(IllegalStateException.class, () -> service.save(stream));
        assertThrows(IllegalStateException.class, () -> service.delete("S"));
        Mockito.verifyNoInteractions(searchService);
    }
}
