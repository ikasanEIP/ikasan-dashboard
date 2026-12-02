package org.ikasan.testharness.it.admin;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.junit.Scenarios;
import org.ikasan.testharness.pages.AdminGridPage;
import org.ikasan.testharness.support.Grid;
import org.ikasan.testharness.support.GridRows;
import org.ikasan.testharness.support.Scenario;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;


import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * Policy management is read only in the dashboard: list, filter and open a policy's profile.
 * Scenarios: expectations/admin/policies.yaml.
 */
@HarnessTest
@Tag("admin")
@Tag("policies")
class PoliciesIT
{
    @Test
    void filterPoliciesByName(AdminGridPage admin)
    {
        Scenario s = Scenarios.one("admin/policies", "filter policies by name");
        Grid grid = admin.open("policyManagement");

        grid.filterBy(0, String.valueOf(s.input().get("filter")));

        GridRows.assertRows(grid.rows(), GridRows.expectedRows(s.expect()), Boolean.TRUE.equals(s.expect().get("rowsExact")),
            "policies filtered by '" + s.input().get("filter") + "'");
    }

    @Test
    void openAPolicyProfile(AdminGridPage admin, Page page)
    {
        Scenario s = Scenarios.one("admin/policies", "open a policy profile");
        String policy = String.valueOf(s.input().get("policy"));
        Grid grid = admin.open("policyManagement");
        grid.filterBy(0, policy);
        grid.waitForText(policy);

        grid.doubleClickRow(policy);

        Locator dialog = Vaadin.dialog(page, String.valueOf(s.expect().get("title")));
        // The fields are found by their labels, so this also checks the labels are texts and not raw keys (the name
        // field was once labelled "text-field.policy-name": its key was misspelt in the English translations).
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> fields = (java.util.Map<String, Object>) s.expect().get("fields");
        fields.forEach((label, value) -> assertThat(Vaadin.field(dialog, label)).hasValue(String.valueOf(value)));
        Vaadin.closeDialog(page, dialog);
        assertThat(dialog).isHidden();
    }
}
