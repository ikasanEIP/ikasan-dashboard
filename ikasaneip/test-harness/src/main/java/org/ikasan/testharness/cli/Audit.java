package org.ikasan.testharness.cli;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * What is out of date after a change to the dashboard or to its tests: read from the sources of this repository,
 * nothing is started and nothing is changed. It is run by hand (and by AI agents following the project's skills),
 * not by the build: nothing fails when the documentation lags, but this says where it does.
 * <ul>
 *     <li><b>Documentation</b>: views without a README, tests and scenarios not described, wrong counts, broken links
 *     (test-harness/docs/views)</li>
 *     <li><b>Dashboard</b>: translation keys missing from a language; and two things to look at, not verdicts: element
 *     ids a test uses that the dashboard does not set, and views with no authority check to be found</li>
 *     <li><b>Skills</b>: files and commands the project's skills name that do not exist (AGENTS.md, skills/)</li>
 * </ul>
 */
public final class Audit
{
    /** A thing found: where it belongs, whether it is a verdict or a prompt to look, and what to do. */
    public record Finding(String section, boolean toLookAt, String message) {}

    public static final String DOCUMENTATION = "Documentation (test-harness/docs/views)";
    public static final String DASHBOARD = "Dashboard";
    public static final String COPIES = "Copies the harness keeps (test-harness/src/main/resources/harness-defaults)";

    /**
     * Files the harness keeps a copy of, so that it builds in its own folder: its copy, and the original in the
     * repository. Ikasan's Solr configset (the Mongo indexes come from the ikasan-mongo jar, so need no copy).
     */
    static final Map<String, String> KEPT_COPIES = Map.of(
        "ikasaneip/test-harness/src/main/resources/harness-defaults/solr-conf",
        "ikasaneip/persistence/solr/solr-distribution/src/main/resources/ikasan/conf");
    public static final String SKILLS = "Skills (AGENTS.md, skills/)";

    /** The areas of docs/views that are not a view of the dashboard. */
    static final Set<String> AREAS = Set.of("access", "rest-api", "ingestion", "job-plan-runs");

    /** Views open to every user on purpose: the login page and the pages a user is sent to when turned away. */
    static final Set<String> PUBLIC_VIEWS = Set.of("LoginView", "NoAccessView", "PageNotFoundView", "RouteNotFoundView");

    private static final Pattern VENDOR = Pattern.compile("(?i)\\b(claude|anthropic|gemini|copilot|cursor|codex|chatgpt|gpt-?\\d|"
        + "openai|llama|sub-?agents?|slash commands?|tool calls?|mcp)\\b");

    private final Path harness;
    private final Path repository;
    private final Path dashboard;
    private final List<Finding> findings = new ArrayList<>();

    /** @param harness the test-harness module of the dashboard repository */
    public Audit(Path harness)
    {
        this.harness = harness.toAbsolutePath().normalize();
        this.repository = this.harness.getParent().getParent();
        this.dashboard = this.harness.getParent().resolve("visualisation/dashboard/src/main");
    }

    /** Whether the folder is the harness of the dashboard repository (the audit reads the dashboard's sources). */
    public boolean applies()
    {
        return Files.isDirectory(dashboard.resolve("java")) && Files.isDirectory(harness.resolve("src/test/java"));
    }

    public List<Finding> run()
    {
        findings.clear();
        documentation();
        translations();
        elementIds();
        authorityChecks();
        skills();
        copies();
        return List.copyOf(findings);
    }

    /** What the checks run so far have found (the tests run one check at a time). */
    List<Finding> findingsSoFar()
    {
        return List.copyOf(findings);
    }

    private void found(String section, String message)
    {
        findings.add(new Finding(section, false, message));
    }

    private void look(String section, String message)
    {
        findings.add(new Finding(section, true, message));
    }

    /** Each copy the harness keeps must be the same as its original: a file added, removed or changed is reported. */
    void copies()
    {
        KEPT_COPIES.forEach((copy, original) -> {
            Path from = repository.resolve(original);
            Path to = repository.resolve(copy);
            if (!Files.isDirectory(from) && !Files.isDirectory(to))
            {
                return;
            }
            if (!Files.isDirectory(from))
            {
                found(COPIES, original + " is not there: the harness's copy " + copy + " has no original to follow."
                    + " Find where it went, and update KEPT_COPIES in Audit.java");
                return;
            }
            Set<String> names = new java.util.TreeSet<>();
            files(from, "").forEach(f -> names.add(from.relativize(f).toString().replace('\\', '/')));
            files(to, "").forEach(f -> names.add(to.relativize(f).toString().replace('\\', '/')));
            List<String> differ = names.stream().filter(name -> {
                Path a = from.resolve(name);
                Path b = to.resolve(name);
                return !Files.isRegularFile(a) || !Files.isRegularFile(b) || !read(a).equals(read(b));
            }).toList();
            if (!differ.isEmpty())
            {
                found(COPIES, copy + " is not the same as " + original + " (" + String.join(", ", differ) + "): copy "
                    + "the original over it, so the harness tests with what the dashboard ships");
            }
        });
    }

    // ---------------------------------------------------------------------------------------------- reading

    private static String read(Path file)
    {
        try
        {
            return Files.readString(file);
        }
        catch (IOException e)
        {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
    }

    private static List<Path> files(Path root, String... endings)
    {
        if (!Files.isDirectory(root))
        {
            return List.of();
        }
        try (Stream<Path> walk = Files.walk(root))
        {
            return walk.filter(Files::isRegularFile).filter(f -> {
                String name = f.getFileName().toString();
                for (String ending : endings)
                {
                    if (name.endsWith(ending))
                    {
                        return true;
                    }
                }
                return false;
            }).filter(f -> !f.toString().contains("/target/") && !f.toString().contains("/node_modules/")).sorted().toList();
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /** The dashboard's routed views: the folder name of docs/views each has, and its class. */
    Map<String, Path> routes()
    {
        Map<String, Path> routes = new TreeMap<>();
        Pattern route = Pattern.compile("@Route\\(\\s*(?:value\\s*=\\s*)?(\"([^\"]*)\"|LoginView\\.ROUTE)");
        for (Path file : files(dashboard.resolve("java"), ".java"))
        {
            Matcher m = route.matcher(read(file));
            if (m.find())
            {
                String key = m.group(1).startsWith("LoginView") ? "login" : m.group(2).isEmpty() ? "dashboard" : m.group(2);
                routes.put(key, file);
            }
        }
        return routes;
    }

    /** Every test method of the harness: {@code package/ClassIT} and the method's name. */
    List<String[]> tests()
    {
        List<String[]> tests = new ArrayList<>();
        Path it = harness.resolve("src/test/java/org/ikasan/testharness/it");
        Pattern method = Pattern.compile("@(?:Test|ParameterizedTest)\\b(?:(?!\\bvoid\\b).)*?\\bvoid\\s+(\\w+)\\s*\\(", Pattern.DOTALL);
        for (Path file : files(it, "IT.java"))
        {
            String cls = it.relativize(file).toString().replace('\\', '/').replaceFirst("\\.java$", "");
            Matcher m = method.matcher(read(file));
            while (m.find())
            {
                tests.add(new String[]{cls, m.group(1)});
            }
        }
        return tests;
    }

    /** The READMEs of docs/views, by their path below it ({@code README.md} is the index). */
    Map<String, String> readmes()
    {
        Map<String, String> readmes = new TreeMap<>();
        Path docs = harness.resolve("docs/views");
        for (Path file : files(docs, "README.md"))
        {
            readmes.put(docs.relativize(file).toString().replace('\\', '/'), read(file));
        }
        return readmes;
    }

    // ---------------------------------------------------------------------------------------- documentation

    private void documentation()
    {
        Map<String, String> readmes = readmes();
        Map<String, Path> routes = routes();

        for (String route : routes.keySet())
        {
            if (!readmes.containsKey(route + "/README.md"))
            {
                found(DOCUMENTATION, "the view '" + route + "' (" + routes.get(route).getFileName() + ") has no README: create docs/views/"
                    + route + "/README.md and add its row to the index");
            }
        }
        for (String readme : readmes.keySet())
        {
            String key = readme.contains("/") ? readme.substring(0, readme.indexOf('/')) : null;
            if (key != null && !routes.containsKey(key) && !AREAS.contains(key))
            {
                found(DOCUMENTATION, "docs/views/" + readme + " is for a view the dashboard no longer has: remove it, and its row in the index");
            }
        }

        // every test is described, under a heading that is its name
        Set<String> methodNames = new TreeSet<>();
        for (String[] test : tests())
        {
            methodNames.add(test[1]);
            String simple = test[0].substring(test[0].indexOf('/') + 1);
            Pattern heading = Pattern.compile("^#### `" + Pattern.quote(test[1]) + "`", Pattern.MULTILINE);
            boolean described = readmes.values().stream().anyMatch(t -> heading.matcher(t).find() && t.contains(simple));
            if (!described)
            {
                found(DOCUMENTATION, "the test " + test[0] + "." + test[1] + " is not described in any README: add it to the README of the "
                    + "view it is about");
            }
        }
        Pattern anyHeading = Pattern.compile("^#### `(\\w+)`", Pattern.MULTILINE);
        readmes.forEach((readme, text) -> {
            Matcher m = anyHeading.matcher(text);
            int headings = 0;
            while (m.find())
            {
                headings++;
                if (!methodNames.contains(m.group(1)))
                {
                    found(DOCUMENTATION, "docs/views/" + readme + " describes `" + m.group(1) + "`, which is not a test any more: "
                        + "remove it, or rename the heading to the test's new name");
                }
            }
            if (!readme.equals("README.md"))
            {
                counts(readme, text, headings, readmes.get("README.md"));
            }
        });

        int scenarios = scenarios(readmes);
        links(readmes);
        totals(routes.size(), scenarios, readmes.get("README.md"));
    }

    /** The words a view's class comment uses to say that it checks no authorities on purpose. */
    static final String OPEN_ON_PURPOSE = "open to every logged in user on purpose";

    /**
     * The totals the index and the harness README state, against what there is. A sentence that has been reworded
     * so that it no longer gives a number is not a finding.
     */
    private void totals(int views, int scenarios, String index)
    {
        List<String[]> tests = tests();
        int methods = tests.size();
        long classes = tests.stream().map(t -> t[0]).distinct().count();
        Path readme = harness.resolve("README.md");
        if (Files.isRegularFile(readme))
        {
            String text = read(readme);
            total(text, "test-harness/README.md", "dashboard's (\\d+) views", "views", views);
            total(text, "test-harness/README.md", "has (\\d+) test methods in \\d+ classes", "test methods", methods);
            total(text, "test-harness/README.md", "has \\d+ test methods in (\\d+) classes", "test classes", (int) classes);
            total(text, "test-harness/README.md", "run (\\d+) YAML scenarios", "scenarios of data-driven tests", scenarios);
        }
        if (index != null)
        {
            total(index, "docs/views/README.md", "has (\\d+) test methods", "test methods", methods);
            total(index, "docs/views/README.md", "(\\d+) in all", "scenarios of data-driven tests", scenarios);
        }
    }

    private void total(String text, String file, String pattern, String what, int actual)
    {
        Matcher m = Pattern.compile(pattern).matcher(text);
        if (m.find() && Integer.parseInt(m.group(1)) != actual)
        {
            found(DOCUMENTATION, file + " says " + m.group(1) + " " + what + "; there are " + actual);
        }
    }

    /** The count line of a README against its headings, and the README's row in the index against the count line. */
    private void counts(String readme, String text, int headings, String index)
    {
        Matcher count = Pattern.compile("^(\\d+) test methods?(?:, (\\d+) scenarios?)?\\.", Pattern.MULTILINE).matcher(text);
        boolean stated = count.find();
        if (headings > 0 && !stated)
        {
            found(DOCUMENTATION, "docs/views/" + readme + " has " + headings + " test(s) and no count line under '## Tests'");
        }
        else if (stated && Integer.parseInt(count.group(1)) != headings)
        {
            found(DOCUMENTATION, "docs/views/" + readme + " says " + count.group(1) + " test methods and describes " + headings
                + ": correct the count line, and the index");
        }
        if (index == null)
        {
            return;
        }
        Matcher row = Pattern.compile("\\]\\(" + Pattern.quote(readme) + "\\) \\|[^\\n]*\\| ([^|\\n]*) \\| ([^|\\n]*) \\|\\s*$",
            Pattern.MULTILINE).matcher(index);
        if (!row.find())
        {
            found(DOCUMENTATION, "the index docs/views/README.md has no row for " + readme);
            return;
        }
        String tests = row.group(1).trim();
        String wanted = stated ? count.group(1) : "**no tests**";
        if (!tests.equals(wanted))
        {
            found(DOCUMENTATION, "the index row of " + readme + " says '" + tests + "' tests; its README says " + wanted);
        }
        String wantedScenarios = stated && count.group(2) != null ? count.group(2) : "";
        if (!row.group(2).trim().equals(wantedScenarios))
        {
            found(DOCUMENTATION, "the index row of " + readme + " says '" + row.group(2).trim() + "' scenarios; its README says '"
                + wantedScenarios + "'");
        }
    }

    /**
     * The scenarios of the files data-driven tests read must each be listed, by name, in a README.
     *
     * @return how many such scenarios there are
     */
    private int scenarios(Map<String, String> readmes)
    {
        int count = 0;
        Path expectations = harness.resolve("expectations");
        Set<String> dataDriven = new TreeSet<>();
        Pattern load = Pattern.compile("Scenarios\\.load(Dir)?\\(([^;]*?)\\);", Pattern.DOTALL);
        for (Path file : files(harness.resolve("src/test/java/org/ikasan/testharness/it"), "IT.java"))
        {
            Matcher m = load.matcher(read(file));
            while (m.find())
            {
                Matcher name = Pattern.compile("\"([a-z-]+/[a-z/-]+)\"").matcher(m.group(2));
                while (name.find())
                {
                    if (m.group(1) != null)
                    {
                        files(expectations.resolve(name.group(1)), ".yaml").forEach(f ->
                            dataDriven.add(expectations.relativize(f).toString().replace('\\', '/')));
                    }
                    else
                    {
                        dataDriven.add(name.group(1) + ".yaml");
                    }
                }
            }
        }
        Pattern scenario = Pattern.compile("^\\s*-\\s*(\\{\\s*)?name:\\s*(.+)$");
        for (String file : dataDriven)
        {
            Path yaml = expectations.resolve(file);
            if (!Files.isRegularFile(yaml))
            {
                continue;
            }
            for (String line : read(yaml).split("\\R"))
            {
                Matcher m = scenario.matcher(line);
                if (!m.find())
                {
                    continue;
                }
                String name = m.group(2).trim();
                if (name.startsWith("\"") || name.startsWith("'"))
                {
                    name = name.substring(1, name.indexOf(name.charAt(0), 1));
                }
                else
                {
                    name = (m.group(1) != null ? name.split(",\\s")[0] : name.split("\\s+#")[0]).trim();
                }
                count++;
                String listed = "`" + name + "`";
                if (readmes.values().stream().noneMatch(t -> t.contains(listed)))
                {
                    found(DOCUMENTATION, "the scenario '" + name + "' of expectations/" + file + " is not listed in any README: add it "
                        + "under its test, in the README of the view it concerns");
                }
            }
        }
        return count;
    }

    private void links(Map<String, String> readmes)
    {
        Path docs = harness.resolve("docs/views");
        Pattern link = Pattern.compile("\\]\\(([^)#\\s]+)(#[^)]*)?\\)");
        readmes.forEach((readme, text) -> {
            Matcher m = link.matcher(text);
            while (m.find())
            {
                String target = m.group(1);
                if (target.startsWith("http"))
                {
                    continue;
                }
                Path resolved = docs.resolve(readme).getParent().resolve(target).normalize();
                if (!Files.exists(resolved))
                {
                    found(DOCUMENTATION, "docs/views/" + readme + " links to " + target + ", which does not exist");
                }
            }
        });
    }

    // -------------------------------------------------------------------------------------------- dashboard

    private void translations()
    {
        Path english = dashboard.resolve("resources/ikasanapp_en.properties");
        Path japanese = dashboard.resolve("resources/ikasanapp_ja.properties");
        if (!Files.isRegularFile(english) || !Files.isRegularFile(japanese))
        {
            return;
        }
        Set<String> en = keys(english);
        Set<String> ja = keys(japanese);
        en.stream().filter(k -> !ja.contains(k)).forEach(k -> found(DASHBOARD, "the text '" + k
            + "' is in ikasanapp_en.properties and not in ikasanapp_ja.properties: a Japanese user is shown the key"));
        ja.stream().filter(k -> !en.contains(k)).forEach(k -> found(DASHBOARD, "the text '" + k
            + "' is in ikasanapp_ja.properties and not in ikasanapp_en.properties"));
    }

    private static Set<String> keys(Path file)
    {
        Properties properties = new Properties();
        try (java.io.Reader in = Files.newBufferedReader(file))
        {
            properties.load(in);
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
        return new TreeSet<>(properties.stringPropertyNames());
    }

    /** Ids the harness finds elements by, that nothing in the user interface modules (visualisation/) mentions. */
    private void elementIds()
    {
        Map<String, Set<String>> used = new TreeMap<>();
        Pattern literal = Pattern.compile("\"(?:[^\"\\\\\\n]|\\\\.)*\"");
        Pattern id = Pattern.compile("#([A-Za-z][\\w-]*)");
        // the page objects and the end-to-end tests: not the harness's own unit tests, whose strings are made up
        List<Path> sources = new ArrayList<>(files(harness.resolve("src/main/java"), ".java"));
        sources.addAll(files(harness.resolve("src/test/java/org/ikasan/testharness/it"), ".java"));
        for (Path file : sources)
        {
            Matcher strings = literal.matcher(read(file));
            while (strings.find())
            {
                Matcher m = id.matcher(strings.group());
                while (m.find())
                {
                    // a colour, not an id
                    if (!m.group(1).matches("(?i)[0-9a-f]{3}|[0-9a-f]{6}"))
                    {
                        used.computeIfAbsent(m.group(1), k -> new TreeSet<>()).add(file.getFileName().toString());
                    }
                }
            }
        }
        if (used.isEmpty())
        {
            return;
        }
        // every module of the user interface: the dashboard, and the designer and graph components it embeds
        StringBuilder ui = new StringBuilder();
        Path modules = dashboard.getParent().getParent().getParent();
        try (Stream<Path> each = Files.list(modules))
        {
            for (Path module : each.filter(Files::isDirectory).sorted().toList())
            {
                for (Path root : List.of(module.resolve("src/main"), module.resolve("frontend")))
                {
                    files(root, ".java", ".js", ".ts", ".html").forEach(f -> ui.append(read(f)).append('\n'));
                }
            }
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
        String all = ui.toString();
        used.forEach((name, where) -> {
            if (!all.contains("\"" + name + "\"") && !all.contains("'" + name + "'"))
            {
                look(DASHBOARD, "the tests find an element by the id '" + name + "' (" + String.join(", ", where)
                    + "), and nothing under visualisation/ names it: it may be set by a library, or have been renamed");
            }
        });
    }

    /** Routed views in whose class no check of the user's authorities is to be found. */
    private void authorityChecks()
    {
        routes().forEach((route, file) -> {
            String name = file.getFileName().toString().replaceFirst("\\.java$", "");
            String source = read(file);
            boolean checked = source.contains("hasAuthorisation")
                || (source.contains("navigateToLandingPage") && source.contains("Authori"));
            // said in the class's own comment (the comment may be wrapped over lines)
            boolean onPurpose = source.replaceAll("[\\s*]+", " ").toLowerCase(java.util.Locale.ROOT).contains(OPEN_ON_PURPOSE);
            if (!checked && !onPurpose && !PUBLIC_VIEWS.contains(name))
            {
                look(DASHBOARD, "the view '" + route + "' (" + name + ") has no check of the user's authorities that this can find: "
                    + "any logged in user may open it. Add the check, or, if the person says it is meant to be open, write 'Open to every logged in user on purpose' and the reason in the class comment");
            }
        });
    }

    // ----------------------------------------------------------------------------------------------- skills

    private void skills()
    {
        Map<String, String> documents = new LinkedHashMap<>();
        Path agents = repository.resolve("AGENTS.md");
        if (Files.isRegularFile(agents))
        {
            documents.put("AGENTS.md", read(agents));
        }
        for (Path file : files(repository.resolve("skills"), ".md"))
        {
            documents.put(repository.relativize(file).toString().replace('\\', '/'), read(file));
        }
        if (documents.isEmpty())
        {
            return;
        }
        // where a path in a skill may be meant from: the skills say which, and these are all of them
        List<Path> bases = List.of(repository, harness.getParent(), harness, dashboard, dashboard.resolve("java/org/ikasan/dashboard"),
            dashboard.getParent().getParent());
        Pattern path = Pattern.compile("`([A-Za-z0-9_.-]+(?:/[A-Za-z0-9_.-]+)+/?)`");
        Pattern command = Pattern.compile("-Dexec\\.args=\"([a-z-]+)");
        documents.forEach((name, text) -> {
            Set<String> missing = new LinkedHashSet<>();
            Matcher m = path.matcher(text);
            while (m.find())
            {
                String named = m.group(1);
                // only what is written as a file or folder of the repository: it has an extension, or ends with a slash
                boolean looksLikeAPath = named.endsWith("/") || named.matches(".*\\.(md|java|yaml|yml|properties|xml|ndjson|json|txt)");
                if (looksLikeAPath && bases.stream().noneMatch(b -> Files.exists(b.resolve(named))))
                {
                    missing.add(named);
                }
            }
            missing.forEach(p -> found(SKILLS, name + " names `" + p + "`, which does not exist: correct the path, or the skill"));
            Matcher c = command.matcher(text);
            while (c.find())
            {
                if (!HarnessCli.COMMANDS.contains(c.group(1)))
                {
                    found(SKILLS, name + " names the harness command '" + c.group(1) + "', which does not exist");
                }
            }
            Matcher vendor = VENDOR.matcher(text);
            if (vendor.find())
            {
                found(SKILLS, name + " names '" + vendor.group() + "': the skills name no vendor, model or agent tool, so that any "
                    + "agent can follow them");
            }
        });
        String entry = documents.get("AGENTS.md");
        documents.keySet().stream().filter(n -> !n.equals("AGENTS.md")).filter(n -> entry == null || !entry.contains(n))
            .forEach(n -> found(SKILLS, n + " is not named in AGENTS.md, so an agent will not find it"));
    }

    // ----------------------------------------------------------------------------------------------- report

    /** The findings as text: what is out of date, then what to look at, each line saying what to do. */
    public static String report(List<Finding> findings)
    {
        StringBuilder out = new StringBuilder();
        long verdicts = findings.stream().filter(f -> !f.toLookAt()).count();
        for (boolean toLookAt : new boolean[]{false, true})
        {
            Map<String, List<String>> bySection = new LinkedHashMap<>();
            findings.stream().filter(f -> f.toLookAt() == toLookAt)
                .forEach(f -> bySection.computeIfAbsent(f.section(), s -> new ArrayList<>()).add(f.message()));
            if (bySection.isEmpty())
            {
                continue;
            }
            out.append(toLookAt ? "\nTO LOOK AT (these may be right as they are: check each, and say what you found)\n" : "OUT OF DATE\n");
            bySection.forEach((section, messages) -> {
                out.append("\n").append(section).append("\n");
                messages.forEach(message -> out.append("  - ").append(message).append("\n"));
            });
        }
        out.append(verdicts == 0 ? "\nnothing out of date" : "\n" + verdicts + " thing(s) out of date");
        long looks = findings.size() - verdicts;
        out.append(looks == 0 ? "" : "; " + looks + " to look at").append("\n");
        return out.toString();
    }
}
