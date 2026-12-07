package org.ikasan.testharness.cli;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The audit's own logic, on a small made-up repository. The real repository is deliberately not audited here: the
 * audit is run by hand, and a lagging README must not fail the build.
 */
class AuditTest
{
    @TempDir
    Path repository;

    private Path harness;

    private void write(String path, String content) throws IOException
    {
        Path file = repository.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    @BeforeEach
    void aRepository() throws IOException
    {
        harness = repository.resolve("ikasaneip/test-harness");
        String ui = "ikasaneip/visualisation/dashboard/src/main/";
        write(ui + "java/org/ikasan/dashboard/ui/a/view/FooView.java", """
            @Route(value = "foo", layout = IkasanAppLayout.class)
            public class FooView { void build() { button.setId("fooButton"); } }
            """);
        write(ui + "java/org/ikasan/dashboard/ui/a/view/BarView.java", """
            @Route(value = "bar")
            public class BarView { void beforeEnter() { if(!ComponentSecurityVisibility.hasAuthorisation(X)) { } } }
            """);
        write(ui + "java/org/ikasan/dashboard/ui/a/view/NoAccessView.java", """
            @Route(value = "noaccess")
            public class NoAccessView { }
            """);
        write(ui + "java/org/ikasan/dashboard/ui/a/view/AboutView.java", """
            /**
             * What the dashboard is. Open to every logged in user
             * on purpose: it shows nothing of anybody's data.
             */
            @Route(value = "about")
            public class AboutView { }
            """);
        write(ui + "resources/ikasanapp_en.properties", "button.save=Save\nbutton.new=New\n");
        write(ui + "resources/ikasanapp_ja.properties", "button.save=保存\n");
        write("ikasaneip/visualisation/designer/src/main/java/Designer.java", "class Designer { String id = \"canvas\"; }");

        String it = "ikasaneip/test-harness/src/test/java/org/ikasan/testharness/it/";
        write(it + "a/FooIT.java", """
            class FooIT
            {
                static Stream<Scenario> rows() { return Scenarios.load("a/rows", "a"); }

                @Test
                @Tag("smoke")
                void fooOpens(Page page) { page.locator("#fooButton").click(); page.locator("#canvas"); }

                @Test
                void fooSaves(Page page) { page.locator("#ghostButton").click(); page.locator("div[style*='#FF0000']"); }

                @ParameterizedTest(name = "{0}")
                @MethodSource("rows")
                void rows(Scenario s) { }
            }
            """);
        write("ikasaneip/test-harness/expectations/a/rows.yaml", """
            scenarios:
              - name: every row, in order
                expect: { total: 1 }
              - { name: no rows, expect: { total: 0 } }
            """);
    }

    private String audit()
    {
        Audit audit = new Audit(harness);
        assertThat(audit.applies()).isTrue();
        return Audit.report(audit.run());
    }

    @Test
    void aRepositoryWithItsDocumentationInStepHasNothingOutOfDate() throws IOException
    {
        write("ikasaneip/test-harness/docs/views/README.md", """
            | View | Route | What it is | Tests | Scenarios |
            |---|---|---|---|---|
            | [Foo](foo/README.md) | `/foo` | Foo. | 3 | 2 |
            | [Bar](bar/README.md) | `/bar` | Bar. | **no tests** |  |
            | [No access](noaccess/README.md) | `/noaccess` | Turned away. | **no tests** |  |
            | [About](about/README.md) | `/about` | What it is. | **no tests** |  |

            The harness has 3 test methods. 1 of them is data-driven: 2 in all.
            """);
        write("ikasaneip/test-harness/docs/views/about/README.md", "# About\n");
        write("ikasaneip/test-harness/README.md", "One README for each of the dashboard's 4 views. The harness has 3 test methods in 1 classes. 1 is data-driven and run 2 YAML scenarios.\n");
        write("ikasaneip/test-harness/docs/views/foo/README.md", """
            # Foo
            ## Tests
            3 test methods, 2 scenarios.
            ### `a/FooIT`
            #### `fooOpens`
            #### `fooSaves`
            #### `rows` (data-driven)
            - `every row, in order`
            - `no rows`
            See [bar](../bar/README.md).
            """);
        write("ikasaneip/test-harness/docs/views/bar/README.md", "# Bar\n## Tests\nNo functional tests cover this view directly.\n");
        write("ikasaneip/test-harness/docs/views/noaccess/README.md", "# No access\n");

        List<Audit.Finding> findings = new Audit(harness).run();

        assertThat(findings).filteredOn(f -> f.section().equals(Audit.DOCUMENTATION)).isEmpty();
        // what is left is about the dashboard: a text with no translation, an id nothing sets, a view with no check
        assertThat(audit())
            .contains("the text 'button.new' is in ikasanapp_en.properties and not in ikasanapp_ja.properties")
            .contains("the tests find an element by the id 'ghostButton' (FooIT.java)")
            .doesNotContain("'fooButton'").doesNotContain("'canvas'").doesNotContain("FF0000")
            .contains("the view 'foo' (FooView) has no check of the user's authorities")
            .doesNotContain("the view 'bar'").doesNotContain("the view 'noaccess'")
            // a view whose class comment says it is open on purpose is not listed
            .doesNotContain("the view 'about'")
            .contains("1 thing(s) out of date; 2 to look at");
    }

    @Test
    void whatTheDocumentationLacksIsListedWithWhatToDo() throws IOException
    {
        write("ikasaneip/test-harness/docs/views/README.md", """
            | View | Route | What it is | Tests | Scenarios |
            |---|---|---|---|---|
            | [Foo](foo/README.md) | `/foo` | Foo. | 5 |  |
            | [Old](old/README.md) | `/old` | Gone. | **no tests** |  |

            The harness has 9 test methods. 1 of them is data-driven: 7 in all.
            """);
        write("ikasaneip/test-harness/README.md", "One README for each of the dashboard's 2 views. The harness has 3 test methods in 6 classes. 1 is data-driven and run 2 YAML scenarios.\n");
        write("ikasaneip/test-harness/docs/views/foo/README.md", """
            # Foo
            ## Tests
            4 test methods, 1 scenario.
            ### `a/FooIT`
            #### `fooOpens`
            #### `fooIsRenamed`
            #### `rows` (data-driven)
            - `every row, in order`
            See [the map](../map/README.md).
            """);
        write("ikasaneip/test-harness/docs/views/old/README.md", "# Old\n");

        assertThat(audit())
            .contains("the view 'bar' (BarView.java) has no README: create docs/views/bar/README.md")
            .contains("the view 'noaccess'")
            .contains("docs/views/old/README.md is for a view the dashboard no longer has")
            .contains("the test a/FooIT.fooSaves is not described in any README")
            .contains("docs/views/foo/README.md describes `fooIsRenamed`, which is not a test any more")
            .contains("docs/views/foo/README.md says 4 test methods and describes 3")
            .contains("the index row of foo/README.md says '5' tests; its README says 4")
            .contains("the index row of foo/README.md says '' scenarios; its README says '1'")
            .contains("the scenario 'no rows' of expectations/a/rows.yaml is not listed in any README")
            .doesNotContain("the scenario 'every row, in order'")
            .contains("docs/views/foo/README.md links to ../map/README.md, which does not exist")
            // the totals the index and the harness README state
            .contains("docs/views/README.md says 9 test methods; there are 3")
            .contains("docs/views/README.md says 7 scenarios of data-driven tests; there are 2")
            .contains("test-harness/README.md says 2 views; there are 4")
            .contains("test-harness/README.md says 6 test classes; there are 1")
            .doesNotContain("test-harness/README.md says 3 test methods")
            .doesNotContain("says 2 scenarios of data-driven tests");
    }

    @Test
    void aSkillThatNamesWhatIsNotThereIsReported() throws IOException
    {
        write("AGENTS.md", "Read `skills/build/SKILL.md`. The tests are in `ikasaneip/test-harness/expectations/a/rows.yaml`.\n");
        write("skills/build/SKILL.md", """
            Edit `ikasaneip/test-harness/expectations/a/gone.yaml` and `docs/views/foo/`.
            Run mvn -q exec:java -Dexec.args="audit" then mvn -q exec:java -Dexec.args="polish".
            Ask Copilot to check.
            """);
        write("skills/extra/SKILL.md", "A skill nobody is pointed at.\n");
        write("ikasaneip/test-harness/docs/views/foo/README.md", "# Foo\n");

        String report = audit();

        assertThat(report)
            .contains("skills/build/SKILL.md names `ikasaneip/test-harness/expectations/a/gone.yaml`, which does not exist")
            .doesNotContain("names `docs/views/foo/`").doesNotContain("names `ikasaneip/test-harness/expectations/a/rows.yaml`")
            .contains("skills/build/SKILL.md names the harness command 'polish', which does not exist")
            .doesNotContain("command 'audit'")
            .contains("skills/build/SKILL.md names 'Copilot'")
            .contains("skills/extra/SKILL.md is not named in AGENTS.md");
    }

    /** A customer's project has no dashboard sources: the audit says it does not apply, and reads nothing. */
    @Test
    void aCopyTheHarnessKeepsThatDiffersFromItsOriginalIsReported() throws IOException
    {
        String original = "ikasaneip/persistence/solr/solr-distribution/src/main/resources/ikasan/conf/";
        String copy = "ikasaneip/test-harness/src/main/resources/harness-defaults/solr-conf/";
        write(original + "managed-schema.xml", "<schema name=\"ikasan\" version=\"2\"/>");
        write(original + "lang/stopwords_en.txt", "a\n");
        write(copy + "managed-schema.xml", "<schema name=\"ikasan\" version=\"1\"/>");
        write(copy + "lang/stopwords_en.txt", "a\n");
        Audit audit = new Audit(harness);
        audit.copies();
        assertThat(Audit.report(audit.findingsSoFar())).contains("solr-conf is not the same as " + original.replaceAll("/$", ""))
            .contains("(managed-schema.xml)").doesNotContain("stopwords");

        write(copy + "managed-schema.xml", "<schema name=\"ikasan\" version=\"2\"/>");
        audit = new Audit(harness);
        audit.copies();
        assertThat(audit.findingsSoFar()).as("the same again").isEmpty();
    }

    @Test
    void theAuditOnlyAppliesInTheDashboardRepository()
    {
        assertThat(new Audit(repository.resolve("somewhere/else")).applies()).isFalse();
    }
}
