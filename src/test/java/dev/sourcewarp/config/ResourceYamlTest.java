package dev.sourcewarp.config;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class ResourceYamlTest {
    @Test void everyShippedYamlResourceParses() throws Exception {
        Path root = Path.of("src", "main", "resources");
        assertTrue(Files.isDirectory(root), "Maven resource directory must exist");
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".yml")).forEach(path -> {
                try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                    new Yaml(new SafeConstructor(new LoaderOptions())).load(reader);
                } catch (Exception e) {
                    fail("Invalid YAML resource: " + path, e);
                }
            });
        }
    }
}
