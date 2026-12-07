package dev.sourcewarp.config;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.InputStream;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PluginDescriptorTest {
    @Test void administratorPermissionIncludesPortalAdministration() {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("plugin.yml")) {
            assertNotNull(in, "plugin.yml must be packaged");
            Map<String, Object> root = new Yaml(new SafeConstructor(new LoaderOptions())).load(in);
            Map<String, Object> permissions = (Map<String, Object>) root.get("permissions");
            Map<String, Object> admin = (Map<String, Object>) permissions.get("sourcewarp.admin");
            Map<String, Object> children = (Map<String, Object>) admin.get("children");
            assertEquals(Boolean.TRUE, children.get("sourcewarp.portal.admin"),
                    "Operators with sourcewarp.admin must be able to administer portals");
        } catch (Exception e) {
            fail("Could not validate plugin.yml permission hierarchy", e);
        }
    }

    @Test void bundledConfigExposesOnlySQLiteStorage() {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("config.yml")) {
            assertNotNull(in, "config.yml must be packaged");
            Map<String, Object> root = new Yaml(new SafeConstructor(new LoaderOptions())).load(in);
            Map<String, Object> database = (Map<String, Object>) root.get("database");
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
            Map<String, Object> root = new Yaml(new SafeConstructor(new LoaderOptions())).load(in);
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
