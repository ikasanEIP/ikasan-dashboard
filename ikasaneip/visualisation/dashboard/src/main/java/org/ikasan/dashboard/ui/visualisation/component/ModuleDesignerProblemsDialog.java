package org.ikasan.dashboard.ui.visualisation.component;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Span;
import org.ikasan.dashboard.ui.general.component.AbstractCloseableResizableDialog;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ModuleDesignProblem;

import java.util.List;
import java.util.function.Consumer;

/**
 * What stops a module design becoming a module, one row a problem: the flow it is in, where in it, and what is wrong.
 * Choosing a row closes the dialog and hands the problem on (the view shows its flow).
 */
public class ModuleDesignerProblemsDialog extends AbstractCloseableResizableDialog
{
    public ModuleDesignerProblemsDialog(List<ModuleDesignProblem> problems, Consumer<ModuleDesignProblem> onChosen)
    {
        this(null, problems, onChosen);
    }

    /**
     * @param introKey the translation key of a line shown above the problems (why they are shown), or null
     * @param problems the problems, in order
     * @param onChosen given the problem whose row the user chose
     */
    public ModuleDesignerProblemsDialog(String introKey, List<ModuleDesignProblem> problems,
                                        Consumer<ModuleDesignProblem> onChosen)
    {
        this.setId("moduleDesignerProblemsDialog");
        this.title.setText(translate("header.module-designer.problems"));

        Span count = new Span(String.format(translate(problems.size() == 1
            ? "label.module-designer.problems-one" : "label.module-designer.problems-many"), problems.size()));
        count.setId("moduleDesignerProblemsCount");

        Grid<ModuleDesignProblem> grid = new Grid<>();
        grid.setId("moduleDesignerProblemsGrid");
        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_WRAP_CELL_CONTENT);
        grid.addColumn(this::flow).setHeader(translate("table-header.module-designer.flow")).setFlexGrow(2);
        grid.addColumn(this::where).setHeader(translate("table-header.module-designer.where")).setFlexGrow(2);
        grid.addColumn(this::message).setHeader(translate("table-header.module-designer.problem")).setFlexGrow(5);
        grid.setItems(problems);
        grid.setSizeFull();
        grid.addItemClickListener(click -> {
            this.close();
            onChosen.accept(click.getItem());
        });

        if (introKey != null)
        {
            Span intro = new Span(translate(introKey));
            intro.setId("moduleDesignerProblemsIntro");
            this.content.add(intro);
        }
        this.content.add(count, grid);
        this.content.setSizeFull();
        this.setWidth("1000px");
        this.setHeight("600px");
    }

    private String flow(ModuleDesignProblem problem)
    {
        if (problem.flowId() == null)
        {
            return "";
        }
        return problem.flowName() == null || problem.flowName().isBlank()
            ? translate("label.module-designer.problem.flow-without-name") : problem.flowName();
    }

    private String where(ModuleDesignProblem problem)
    {
        return switch (problem.place())
        {
            case MODULE -> translate("label.module-designer.problem.module");
            case FLOW -> translate("label.module-designer.problem.flow");
            case COMPONENT -> problem.name() != null ? problem.name()
                : String.format(translate("label.module-designer.problem.component-without-name"),
                    translate(problem.componentType().labelKey()));
            case ROUTE -> problem.name();
        };
    }

    private String message(ModuleDesignProblem problem)
    {
        return String.format(translate(problem.code().messageKey()), problem.arguments().toArray());
    }

    private String translate(String key)
    {
        return getTranslation(key, UI.getCurrent().getLocale());
    }
}
