package org.ikasan.testharness.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A project that runs the harness on its own data (customer-template) has no config/ defaults and no docker/ of its
 * own: it gets the ones bundled with the harness, and its own files where it has them.
 */
class BundledDefaultsTest
{
    private String root;

    @BeforeEach
    void useTheTemplateAsTheProject()
    {
        root = System.getProperty("harness.root");
        System.setProperty("harness.root", ConfigLoader.harnessRoot().resolve("customer-template").toString());
    }

    @AfterEach
    void restore()
    {
        if (root == null)
        {
            System.clearProperty("harness.root");
        }
        else
        {
            System.setProperty("harness.root", root);
        }
    }

    @Test
    void configurationComesFromTheBundledDefaultsWithTheProjectsSettingsOnTop()
    {
        HarnessConfig config = ConfigLoader.load(Map.of(), new Properties());

        assertThat(config.env()).isEqualTo("compose-mongo");
        assertThat(config.dashboard().url()).as("a bundled default").isEqualTo("http://localhost:9190");
        assertThat(config.seed().dataset()).as("the project's config/harness.yaml").isEqualTo("sample");
        assertThat(ConfigLoader.load(Map.of("HARNESS_ENV", "compose-solr"), new Properties()).backend())
            .as("a bundled environment").isEqualTo(HarnessConfig.Backend.solr);
    }

    @Test
    void filesTheProjectLacksAreTheBundledOnes()
    {
        Path compose = ConfigLoader.resolveOrDefault("docker/compose.yml");
        assertThat(compose).exists();
        assertThat(compose).as("not the project's").doesNotHaveToString(ConfigLoader.resolve("docker/compose.yml").toString());
        assertThat(compose.resolveSibling("dashboard").resolve("application-harness.properties")).exists();
        assertThat(ConfigLoader.resolveOrDefault("no/such/dir", "mongo-indexes").resolve("apply-indexes.js")).exists();
        assertThat(Files.isDirectory(ConfigLoader.resolveOrDefault("no/such/dir", "solr-conf"))).isTrue();
    }

    @Test
    void theProjectsOwnFilesWin()
    {
        assertThat(ConfigLoader.resolveOrDefault("config/harness.yaml")).isEqualTo(ConfigLoader.resolve("config/harness.yaml"));
    }
}
