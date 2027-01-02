package org.ikasan.dashboard.ui.visualisation.actions;

import com.github.mvysny.kaributesting.v10.MockVaadin;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import org.ikasan.dashboard.ui.visualisation.component.BusinessStreamSaveAsDialog;
import org.ikasan.designer.model.StoredDiagram;
import org.ikasan.mongo.persistence.business.stream.metadata.model.BusinessStreamMetaDataImpl;
import org.ikasan.spec.metadata.model.BusinessStreamMetaData;
import org.ikasan.spec.metadata.service.BusinessStreamMetaDataService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;

import static com.github.mvysny.kaributesting.v10.LocatorJ._assertNone;
import static com.github.mvysny.kaributesting.v10.LocatorJ._click;
import static com.github.mvysny.kaributesting.v10.LocatorJ._get;
import static com.github.mvysny.kaributesting.v10.LocatorJ._setValue;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Save and Save as of the business stream designer replace a stored stream only when it is the one that was opened, or
 * when the user says so. The designer is told that a drawing is saved only when it is in the store.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class BusinessStreamSaveTest
{
    private final BusinessStreamMetaDataService<BusinessStreamMetaData> store = mock(BusinessStreamMetaDataService.class);
    private final List<StoredDiagram> saved = new ArrayList<>();

    private final BusinessStreamMetaData opened = stream("Orders", "All orders", "[\"opened\"]");

    @Before
    public void setup()
    {
        MockVaadin.setup();
    }

    @After
    public void tearDown()
    {
        MockVaadin.tearDown();
    }

    private static BusinessStreamMetaData stream(String name, String description, String json)
    {
        BusinessStreamMetaData stream = new BusinessStreamMetaDataImpl();
        stream.setId(name);
        stream.setName(name);
        stream.setDescription(description);
        stream.setJson(json);
        return stream;
    }

    private void save()
    {
        new BusinessStreamSaveFunction(store).save(StoredBusinessStreams.describe(opened), "[\"mine\"]", saved::add);
    }

    private BusinessStreamSaveAsDialog saveAs(String name)
    {
        new BusinessStreamSaveAsFunction(store).saveAs("[\"mine\"]", saved::add);
        BusinessStreamSaveAsDialog dialog = _get(BusinessStreamSaveAsDialog.class);
        _setValue(_get(dialog, TextField.class), name);
        _setValue(_get(dialog, TextArea.class), "My description");
        _click(_get(dialog, Button.class, spec -> spec.withText(UI.getCurrent().getTranslation("button.save"))));
        return dialog;
    }

    private BusinessStreamMetaData stored()
    {
        ArgumentCaptor<BusinessStreamMetaData> stored = ArgumentCaptor.forClass(BusinessStreamMetaData.class);
        verify(store).save(stored.capture());
        return stored.getValue();
    }

    private static ConfirmDialog question(String id)
    {
        return _get(ConfirmDialog.class, spec -> spec.withId(id));
    }

    /** The browser closes the question, whichever button is pressed. */
    private static void confirm(ConfirmDialog question)
    {
        ComponentUtil.fireEvent(question, new ConfirmDialog.ConfirmEvent(question, true));
        question.close();
    }

    private static void cancel(ConfirmDialog question)
    {
        ComponentUtil.fireEvent(question, new ConfirmDialog.CancelEvent(question, true));
        question.close();
    }

    private void assertNothingSaved()
    {
        verify(store, never()).save(any());
        assertTrue("the designer is not told that the drawing is saved", saved.isEmpty());
    }

    @Test
    public void theStreamThatWasOpenedIsSavedWithoutAQuestion()
    {
        when(store.findById("Orders")).thenReturn(stream("Orders", "All orders", "[\"opened\"]"));

        save();

        _assertNone(ConfirmDialog.class);
        assertEquals("[\"mine\"]", stored().getJson());
        assertEquals("All orders", stored().getDescription());
        // and the next save compares with what is stored now
        assertEquals(List.of(StoredBusinessStreams.describe(stream("Orders", "All orders", "[\"mine\"]"))), saved);
    }

    @Test
    public void aStreamSomeoneElseSavedIsReplacedOnlyWhenTheUserSaysSo()
    {
        when(store.findById("Orders")).thenReturn(stream("Orders", "All orders", "[\"theirs\"]"));

        save();
        cancel(question("businessStreamChangedDialog"));
        assertNothingSaved();

        save();
        confirm(question("businessStreamChangedDialog"));
        assertEquals("[\"mine\"]", stored().getJson());
        assertEquals(1, saved.size());
    }

    @Test
    public void aStreamWithAnotherDescriptionIsAChangedStream()
    {
        when(store.findById("Orders")).thenReturn(stream("Orders", "Orders of today", "[\"opened\"]"));

        save();

        question("businessStreamChangedDialog");
        assertNothingSaved();
    }

    @Test
    public void aStreamThatWasDeletedIsSavedAgainOnlyWhenTheUserSaysSo()
    {
        save();
        cancel(question("businessStreamDeletedDialog"));
        assertNothingSaved();

        save();
        confirm(question("businessStreamDeletedDialog"));
        assertEquals("[\"mine\"]", stored().getJson());
        assertEquals(1, saved.size());
    }

    @Test
    public void aDrawingIsNotSavedWhenTheStoreFails()
    {
        when(store.findById("Orders")).thenReturn(opened);
        doThrow(new IllegalStateException("the store is down")).when(store).save(any());
        save();
        assertTrue(saved.isEmpty());

        when(store.findById("Orders")).thenThrow(new IllegalStateException("the store is down"));
        save();
        saveAs("Orders");
        assertTrue(saved.isEmpty());
    }

    @Test
    public void saveAsStoresANewStream()
    {
        BusinessStreamSaveAsDialog dialog = saveAs("Invoices");

        _assertNone(ConfirmDialog.class);
        assertEquals("Invoices", stored().getId());
        assertEquals("My description", stored().getDescription());
        assertEquals(List.of(StoredBusinessStreams.describe(stream("Invoices", "My description", "[\"mine\"]"))), saved);
        assertFalse(dialog.isOpened());
    }

    @Test
    public void saveAsReplacesAStreamOfTheNameOnlyWhenTheUserSaysSo()
    {
        when(store.findById("Orders")).thenReturn(opened);

        BusinessStreamSaveAsDialog dialog = saveAs("Orders");
        cancel(question("replaceBusinessStreamDialog"));
        assertNothingSaved();
        assertTrue("the user can give another name", dialog.isOpened());

        _click(_get(dialog, Button.class, spec -> spec.withText(UI.getCurrent().getTranslation("button.save"))));
        confirm(question("replaceBusinessStreamDialog"));
        assertEquals("[\"mine\"]", stored().getJson());
        assertEquals(1, saved.size());
        assertFalse(dialog.isOpened());
    }

    @Test
    public void theVersionTellsWhereANameEnds()
    {
        assertNotEquals(StoredBusinessStreams.describe(stream("ab", "c", "[]")).version(),
            StoredBusinessStreams.describe(stream("a", "bc", "[]")).version());
        assertEquals(StoredBusinessStreams.describe(stream("a", null, "[]")), StoredBusinessStreams.describe(stream("a", null, "[]")));
    }
}
