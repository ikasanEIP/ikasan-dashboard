package org.ikasan.esb.service.module.design;

import org.junit.Test;
import org.mockito.Mockito;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

/** Designs are kept under ids made from their names, so they never share an id with records of other types. */
public class ModuleDesignServiceImplTest
{
    private final ModuleDesignDao dao = Mockito.mock(ModuleDesignDao.class);
    private final ModuleDesignService service = new ModuleDesignServiceImpl(dao);

    @Test
    public void save_sets_the_id_from_the_name()
    {
        ModuleDesign design = new ModuleDesignImpl();
        design.setName("orders");

        service.save(design);

        assertEquals("orders-moduleDesign", design.getId());
        Mockito.verify(dao).save(design);
    }

    @Test
    public void find_and_delete_use_the_id_made_from_the_name()
    {
        ModuleDesign design = new ModuleDesignImpl();
        Mockito.when(dao.findById("orders-moduleDesign")).thenReturn(design);

        assertSame(design, service.findByName("orders"));
        service.deleteByName("orders");

        Mockito.verify(dao).delete("orders-moduleDesign");
    }

    @Test
    public void find_all_is_passed_to_the_store()
    {
        List<ModuleDesign> designs = List.of(new ModuleDesignImpl());
        Mockito.when(dao.findAll(5, 10)).thenReturn(designs);

        assertSame(designs, service.findAll(5, 10));
    }

    @Test
    public void a_design_without_a_name_is_refused()
    {
        ModuleDesign design = new ModuleDesignImpl();
        design.setName(" ");

        assertThrows(IllegalArgumentException.class, () -> service.save(design));
        assertThrows(IllegalArgumentException.class, () -> service.findByName(null));
        Mockito.verifyNoInteractions(dao);
    }
}
