package dev.sourcewarp.config;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.InputStream;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PluginDescriptorTest {
    private static Yaml strictYaml() {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        return new Yaml(new SafeConstructor(options));
    }

    @Test void allBundledYamlResourcesHaveUniqueKeys() throws Exception {
        Path resources = Path.of("src/main/resources");
        try (var paths = Files.walk(resources)) {
            for (Path path : paths.filter(Files::isRegularFile)
                    .filter(file -> file.toString().endsWith(".yml") || file.toString().endsWith(".yaml"))
                    .toList()) {
                try (Reader reader = Files.newBufferedReader(path)) {
                    strictYaml().loadAll(reader).forEach(ignored -> { });
                } catch (Exception error) {
                    fail("Invalid or duplicate YAML key in " + path, error);
                }
            }
        }
    }

    private static Map<?, ?> asMap(Object value) {
        assertInstanceOf(Map.class, value);
        return (Map<?, ?>) value;
    }

    @Test void administratorPermissionIncludesPortalAdministration() {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("plugin.yml")) {
            assertNotNull(in, "plugin.yml must be packaged");
            Map<?, ?> root = asMap(strictYaml().load(in));
            Map<?, ?> permissions = asMap(root.get("permissions"));
            Map<?, ?> admin = asMap(permissions.get("sourcewarp.admin"));
            Map<?, ?> children = asMap(admin.get("children"));
            assertEquals(Boolean.TRUE, children.get("sourcewarp.portal.admin"),
                    "Operators with sourcewarp.admin must be able to administer portals");
        } catch (Exception e) {
            fail("Could not validate plugin.yml permission hierarchy", e);
        }
    }

    @Test void bundledConfigExposesOnlySQLiteStorage() {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("config.yml")) {
            assertNotNull(in, "config.yml must be packaged");
            Map<?, ?> root = asMap(strictYaml().load(in));
            Map<?, ?> database = asMap(root.get("database"));
            assertNotNull(database);
            assertEquals("sourcewarp.db", database.get("sqlite-file"));
            assertFalse(database.containsKey("mysql"), "MySQL settings must not be exposed");
            assertFalse(database.containsKey("type"), "Storage engine is fixed to SQLite");
        } catch (Exception e) {
            fail("Could not validate SQLite-only config", e);
        }
    }

    @Test void pluginDescriptorDeclaresPaperRuntimeDatabaseLibraries() {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("plugin.yml")) {
            assertNotNull(in, "plugin.yml must be packaged");
            Map<?, ?> root = asMap(strictYaml().load(in));
            Object raw = root.get("libraries");
            assertInstanceOf(java.util.List.class, raw);
            var libraries = (java.util.List<?>) raw;
            assertTrue(libraries.contains("org.xerial:sqlite-jdbc:3.54.1.0"));
            assertTrue(libraries.contains("com.zaxxer:HikariCP:7.1.0"));
            assertEquals(2, libraries.size(), "SQLite-only runtime must not download unused database drivers");
            assertTrue(libraries.stream().noneMatch(value -> value.toString().toLowerCase().contains("mariadb")
                    || value.toString().toLowerCase().contains("mysql")));
        } catch (Exception e) {
            fail("Could not validate plugin.yml runtime libraries", e);
        }
    }
}
