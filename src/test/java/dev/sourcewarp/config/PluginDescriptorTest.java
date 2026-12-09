package dev.sourcewarp.config;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.InputStream;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PluginDescriptorTest {
    private static Map<?, ?> asMap(Object value) {
        assertInstanceOf(Map.class, value);
        return (Map<?, ?>) value;
    }

    @Test void administratorPermissionIncludesPortalAdministration() {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("plugin.yml")) {
            assertNotNull(in, "plugin.yml must be packaged");
            Map<?, ?> root = asMap(new Yaml(new SafeConstructor(new LoaderOptions())).load(in));
            Map<?, ?> permissions = asMap(root.get("permissions"));
            Map<?, ?> admin = asMap(permissions.get("sourcewarp.admin"));
            Map<?, ?> children = asMap(admin.get("children"));
            assertEquals(Boolean.TRUE, children.get("sourcewarp.portal.admin"),
                    "Operators with sourcewarp.admin must be able to administer portals");
        } catch (Exception e) {
            fail("Could not validate plugin.yml permission hierarchy", e);
        }
    }

    @Test void pluginDescriptorDeclaresPaperRuntimeDatabaseLibraries() {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("plugin.yml")) {
            assertNotNull(in, "plugin.yml must be packaged");
            Map<String, Object> root = new Yaml(new SafeConstructor(new LoaderOptions())).load(in);
            Object raw = root.get("libraries");
            assertInstanceOf(java.util.List.class, raw);
            var libraries = (java.util.List<?>) raw;
            assertTrue(libraries.contains("org.xerial:sqlite-jdbc:3.46.1.3"));
            assertTrue(libraries.contains("com.zaxxer:HikariCP:5.1.0"));
        } catch (Exception e) {
            fail("Could not validate plugin.yml runtime libraries", e);
        }
    }
}
