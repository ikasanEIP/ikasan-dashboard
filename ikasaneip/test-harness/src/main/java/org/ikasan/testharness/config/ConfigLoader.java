package org.ikasan.testharness.config;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 * Loads the harness configuration. Layers, later wins:
 * <ol>
 *     <li>{@code config/harness.default.yaml} (the project's own, else the one bundled in the harness jar; likewise
 *     the environment file)</li>
 *     <li>{@code config/environments/<env>.yaml} where env comes from {@code HARNESS_ENV} / {@code -Dharness.env}
 *     (default {@code compose-mongo})</li>
 *     <li>{@code config/harness.yaml} (optional): the project's own settings, for every environment</li>
 *     <li>{@code config/local.yaml} (optional, git-ignored): one person's settings</li>
 *     <li>system properties {@code -Dharness.<section>.<key>=value}</li>
 *     <li>environment variables {@code HARNESS_<SECTION>_<KEY>}</li>
 * </ol>
 * Keys are matched case-insensitively and underscores are ignored, so {@code HARNESS_RUN_EXPECTTIMEOUTSECONDS} and
 * {@code HARNESS_RUN_EXPECT_TIMEOUT_SECONDS} both set {@code run.expectTimeoutSeconds}. List values are
 * comma separated. All relative paths in the configuration resolve against {@link #harnessRoot()}.
 */
public final class ConfigLoader
{
    private static final YAMLMapper YAML = YAMLMapper.builder().build();
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static volatile HarnessConfig cached;
    private static final Map<String, HarnessConfig> BY_ENV = new java.util.concurrent.ConcurrentHashMap<>();

    /** The environment name that runs every end-to-end test on each backend (MongoBackendSuite, SolrBackendSuite). */
    public static final String ALL = "all";

    private ConfigLoader() {}

    /** The configuration for this JVM, loaded once from the process environment and system properties. */
    public static HarnessConfig get()
    {
        if (cached == null)
        {
            synchronized (ConfigLoader.class)
            {
                if (cached == null)
                {
                    cached = load(System.getenv(), System.getProperties());
                }
            }
        }
        return cached;
    }

    /**
     * The configuration of a named environment (e.g. {@code compose-solr}), loaded once per name: one run can use
     * several environments, as the per-backend suites do. A blank name means {@link #get()}.
     */
    public static HarnessConfig get(String envName)
    {
        if (envName == null || envName.isBlank())
        {
            return get();
        }
        return BY_ENV.computeIfAbsent(envName, name -> load(name, System.getenv(), System.getProperties()));
    }

    /** Root of the test-harness module: {@code -Dharness.root}, else the working directory. */
    public static Path harnessRoot()
    {
        return Path.of(System.getProperty("harness.root", System.getProperty("user.dir"))).toAbsolutePath().normalize();
    }

    /** Resolve a configured path against the harness root. */
    public static Path resolve(String path)
    {
        Path p = Path.of(path);
        return p.isAbsolute() ? p : harnessRoot().resolve(p).normalize();
    }

    /** Where the harness jar keeps the files a project need not supply: config/, docker/, the datastore definitions. */
    public static final String DEFAULTS = "harness-defaults";

    private static Path defaultsDir;
    private static boolean defaultsLooked;

    /**
     * A file or directory the harness ships with: the one under the harness root when the project has it, else the
     * copy bundled in the harness jar. Data and expectations are never bundled: they are the project's own.
     */
    public static Path resolveOrDefault(String path)
    {
        return resolveOrDefault(path, path);
    }

    /**
     * A file only the harness itself supplies (harness-defaults/{@code name}), such as the datastore definitions.
     * Fails, naming it, when it is not there.
     */
    public static Path bundled(String name)
    {
        Path path = bundledPath(name);
        if (!Files.exists(path))
        {
            throw new IllegalStateException("the harness has no " + name + " bundled (" + path + "): build the harness "
                + "(mvn install), or use a harness jar that has it");
        }
        return path;
    }

    /** Where {@link #bundled(String)} would find it, whether or not it is there. */
    public static Path bundledPath(String name)
    {
        Path defaults = defaultsDir();
        return (defaults != null ? defaults : resolve("target/" + DEFAULTS)).resolve(name).normalize();
    }

    /** As {@link #resolveOrDefault(String)}, for a file bundled under another name than its path in this repository. */
    public static Path resolveOrDefault(String path, String bundledPath)
    {
        Path inRoot = resolve(path);
        if (Files.exists(inRoot))
        {
            return inRoot;
        }
        Path defaults = defaultsDir();
        if (defaults != null && Files.exists(defaults.resolve(bundledPath)))
        {
            return defaults.resolve(bundledPath).normalize();
        }
        return inRoot;
    }

    /**
     * The bundled defaults as real files (docker mounts them): the classes directory when the harness runs from
     * source, else the jar's copy, extracted once per JVM to {@code target/harness-defaults} under the harness root.
     * Null when nothing is bundled.
     */
    static synchronized Path defaultsDir()
    {
        if (defaultsLooked)
        {
            return defaultsDir;
        }
        defaultsLooked = true;
        java.net.URL url = ConfigLoader.class.getResource("/" + DEFAULTS + "/config/harness.default.yaml");
        if (url == null)
        {
            return null;
        }
        try
        {
            if ("file".equals(url.getProtocol()))
            {
                defaultsDir = Path.of(url.toURI()).getParent().getParent();
                return defaultsDir;
            }
            Path target = resolve("target/" + DEFAULTS);
            String spec = url.toString();
            java.net.URI jar = java.net.URI.create(spec.substring(0, spec.indexOf("!/")));
            try (java.nio.file.FileSystem fs = java.nio.file.FileSystems.newFileSystem(jar, Map.of()))
            {
                Path source = fs.getPath("/" + DEFAULTS);
                try (java.util.stream.Stream<Path> files = Files.walk(source))
                {
                    for (Path file : (Iterable<Path>) files::iterator)
                    {
                        Path copy = target.resolve(source.relativize(file).toString());
                        if (Files.isDirectory(file))
                        {
                            Files.createDirectories(copy);
                        }
                        else
                        {
                            Files.createDirectories(copy.getParent());
                            Files.copy(file, copy, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        }
                    }
                }
            }
            defaultsDir = target;
            return defaultsDir;
        }
        catch (IOException | java.net.URISyntaxException e)
        {
            throw new IllegalStateException("Cannot unpack the harness defaults from " + url, e);
        }
    }

    /** A config file: the project's own under {@code config/}, else the bundled one; empty when there is neither. */
    private static ObjectNode readConfig(String name)
    {
        Path file = harnessRoot().resolve("config").resolve(name);
        if (Files.exists(file))
        {
            return readYaml(file);
        }
        try (java.io.InputStream in = ConfigLoader.class.getResourceAsStream("/" + DEFAULTS + "/config/" + name))
        {
            if (in == null)
            {
                return null;
            }
            JsonNode node = YAML.readTree(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            return node instanceof ObjectNode o ? o : JsonNodeFactory.instance.objectNode();
        }
        catch (IOException e)
        {
            throw new UncheckedIOException("Cannot read the bundled config/" + name, e);
        }
    }

    public static HarnessConfig load(Map<String, String> env, Map<Object, Object> props)
    {
        return load(null, env, props);
    }

    /**
     * Load the configuration of the named environment, or (blank name) of {@code HARNESS_ENV}, else
     * {@code -Dharness.env}, else {@code compose-mongo}.
     */
    public static HarnessConfig load(String envName, Map<String, String> env, Map<Object, Object> props)
    {
        envName = firstNonBlank(envName, env.get("HARNESS_ENV"), (String) props.get("harness.env"), "compose-mongo");
        if (ALL.equals(envName))
        {
            // -Dharness.env=all: each per-backend suite names its own environment; anything asking for the run's
            // configuration (timeouts, say, which are the same for both) gets the first backend's
            envName = "compose-mongo";
        }
        envName = onStack(envName, firstNonBlank(env.get("HARNESS_STACK"), (String) props.get("harness.stack"), ""));
        Path configDir = harnessRoot().resolve("config");
        ObjectNode envConfig = readConfig("environments/" + envName + ".yaml");
        if (envConfig == null)
        {
            throw new IllegalArgumentException("Unknown harness environment '" + envName + "': "
                + configDir.resolve("environments").resolve(envName + ".yaml") + " does not exist, and the harness has none of that name");
        }

        ObjectNode merged = readConfig("harness.default.yaml");
        if (merged == null)
        {
            throw new IllegalStateException("No harness configuration: " + configDir.resolve("harness.default.yaml")
                + " does not exist and none is bundled with the harness");
        }
        deepMerge(merged, envConfig);
        deepMerge(merged, readYaml(configDir.resolve("harness.yaml")));
        deepMerge(merged, readYaml(configDir.resolve("local.yaml")));
        for (Map.Entry<Object, Object> e : props.entrySet())
        {
            String key = String.valueOf(e.getKey());
            if (key.startsWith("harness.") && !key.equals("harness.env") && !key.equals("harness.root")
                && !key.equals("harness.stack"))
            {
                override(merged, key.substring("harness.".length()).split("\\.", 2), String.valueOf(e.getValue()));
            }
        }
        for (Map.Entry<String, String> e : env.entrySet())
        {
            if (e.getKey().startsWith("HARNESS_") && !e.getKey().equals("HARNESS_ENV") && !e.getKey().equals("HARNESS_STACK"))
            {
                overrideFromEnv(merged, e.getKey().substring("HARNESS_".length()), e.getValue());
            }
        }
        merged.put("env", envName);

        // ${env} in expectation paths layers per-environment overrides
        JsonNode paths = merged.path("expectations").path("paths");
        if (paths instanceof ArrayNode array)
        {
            for (int i = 0; i < array.size(); i++)
            {
                array.set(i, array.get(i).asString().replace("${env}", envName));
            }
        }
        decryptSecrets(merged);
        return JSON.treeToValue(merged, HarnessConfig.class);
    }

    /**
     * Every setting written {@code ENC(...)} (in a file or in the environment) is decrypted with
     * {@code secrets.privateKeyLocation}, as Ikasan modules decrypt theirs ({@link Encryption}). A run that has such a
     * setting and no key stops here, naming the setting but never its value.
     */
    private static void decryptSecrets(ObjectNode merged)
    {
        String key = merged.path("secrets").path("privateKeyLocation").asString("");
        merged.properties().forEach(section -> {
            if (section.getValue() instanceof ObjectNode values)
            {
                values.properties().forEach(setting -> {
                    JsonNode value = setting.getValue();
                    if (value.isString() && Encryption.isEncrypted(value.asString()))
                    {
                        String name = section.getKey() + "." + setting.getKey();
                        if (key.isBlank())
                        {
                            throw new IllegalStateException(name + " is encrypted (ENC(...)) and secrets.privateKeyLocation "
                                + "is not set: give the private key's file, e.g. HARNESS_SECRETS_PRIVATEKEYLOCATION=~/.ikasan/harness.pem");
                        }
                        try
                        {
                            values.put(setting.getKey(), Encryption.decrypt(value.asString(), Encryption.path(key)));
                        }
                        catch (IllegalStateException e)
                        {
                            throw new IllegalStateException(name + ": " + e.getMessage(), e);
                        }
                    }
                });
            }
        });
    }

    /**
     * The per-backend suites (-Dharness.env=all) name the compose environments; {@code harness.stack} (or
     * HARNESS_STACK) runs them on another stack instead: {@code local} turns compose-solr into local-solr, for
     * machines without docker.
     */
    static String onStack(String envName, String stack)
    {
        if (stack == null || stack.isBlank() || stack.equals("compose") || !envName.startsWith("compose-"))
        {
            return envName;
        }
        return stack + "-" + envName.substring("compose-".length());
    }

    private static ObjectNode readYaml(Path file)
    {
        if (!Files.exists(file))
        {
            return JsonNodeFactory.instance.objectNode();
        }
        try
        {
            JsonNode node = YAML.readTree(Files.readString(file));
            return node instanceof ObjectNode o ? o : JsonNodeFactory.instance.objectNode();
        }
        catch (IOException e)
        {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
    }

    static void deepMerge(ObjectNode base, ObjectNode override)
    {
        for (Map.Entry<String, JsonNode> e : override.properties())
        {
            JsonNode existing = base.get(e.getKey());
            if (existing instanceof ObjectNode existingObject && e.getValue() instanceof ObjectNode overrideObject)
            {
                deepMerge(existingObject, overrideObject);
            }
            else
            {
                base.set(e.getKey(), e.getValue());
            }
        }
    }

    private static String norm(String s)
    {
        return s.replace("_", "").replace("-", "").toLowerCase(Locale.ROOT);
    }

    private static String findKey(ObjectNode node, String wanted)
    {
        Iterator<String> names = node.propertyNames().iterator();
        while (names.hasNext())
        {
            String name = names.next();
            if (norm(name).equals(norm(wanted)))
            {
                return name;
            }
        }
        return null;
    }

    /** {@code HARNESS_DASHBOARD_URL}: the first segment that names a section selects it, the rest names the key. */
    private static void overrideFromEnv(ObjectNode root, String rest, String value)
    {
        Iterator<String> names = root.propertyNames().iterator();
        while (names.hasNext())
        {
            String section = names.next();
            String prefix = section.toUpperCase(Locale.ROOT);
            if (rest.equals(prefix) || rest.startsWith(prefix + "_"))
            {
                String remainder = rest.substring(prefix.length()).replaceFirst("^_", "");
                override(root, remainder.isEmpty() ? new String[]{section} : new String[]{section, remainder}, value);
                return;
            }
        }
    }

    private static void override(ObjectNode root, String[] path, String value)
    {
        String sectionKey = findKey(root, path[0]);
        if (sectionKey == null)
        {
            return;
        }
        if (path.length == 1)
        {
            root.set(sectionKey, coerce(root.get(sectionKey), value));
            return;
        }
        if (root.get(sectionKey) instanceof ObjectNode section)
        {
            String key = findKey(section, path[1]);
            if (key != null)
            {
                section.set(key, coerce(section.get(key), value));
            }
        }
    }

    /** Coerce a string override to the type of the value it replaces. */
    private static JsonNode coerce(JsonNode current, String raw)
    {
        JsonNodeFactory f = JsonNodeFactory.instance;
        if (current != null && current.isArray())
        {
            ArrayNode array = f.arrayNode();
            Arrays.stream(raw.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(array::add);
            return array;
        }
        if (current != null && current.isBoolean())
        {
            return f.booleanNode(raw.equalsIgnoreCase("true") || raw.equals("1"));
        }
        if (current != null && current.isNumber())
        {
            // a decimal (e.g. run.timeoutScale=1.5) stays one
            return current.isIntegralNumber() && !raw.contains(".") ? f.numberNode(Long.parseLong(raw.trim()))
                : f.numberNode(Double.parseDouble(raw.trim()));
        }
        return f.stringNode(raw);
    }

    private static String firstNonBlank(String... values)
    {
        for (String v : values)
        {
            if (v != null && !v.isBlank())
            {
                return v;
            }
        }
        return null;
    }
}
