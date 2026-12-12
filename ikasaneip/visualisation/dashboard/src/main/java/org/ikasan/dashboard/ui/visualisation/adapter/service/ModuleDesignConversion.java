package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.spec.metadata.model.ModuleMetaData;

import java.util.List;

/**
 * What a module design becomes: its module metadata when it has no problem, else no metadata and the problems.
 *
 * @param moduleMetaData the module, or null when there are problems
 * @param problems everything that stops it being a module, in the order the design shows them
 */
public record ModuleDesignConversion(ModuleMetaData moduleMetaData, List<ModuleDesignProblem> problems)
{
    public ModuleDesignConversion
    {
        problems = List.copyOf(problems);
    }

    public boolean isComplete()
    {
        return problems.isEmpty();
    }
}
