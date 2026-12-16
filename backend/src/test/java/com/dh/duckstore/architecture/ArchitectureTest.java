package com.dh.duckstore.architecture;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Module and layer boundaries, checked on every build by reading the imports of every main source file.
 * A violation fails the build with the file and the import that broke the rule.
 */
class ArchitectureTest {

    private static final Path MAIN = Path.of("src/main/java/com/dh/duckstore");
    private static final Pattern IMPORT = Pattern.compile("^import\\s+(?:static\\s+)?([\\w.]+)", Pattern.MULTILINE);

    private record SourceFile(String pkg, Path path, List<String> imports) {
    }

    private static List<SourceFile> sources;

    @BeforeAll
    static void readSources() throws IOException {
        try (Stream<Path> files = Files.walk(MAIN)) {
            sources = files.filter(p -> p.toString().endsWith(".java")).map(ArchitectureTest::parse).toList();
        }
        assertThat(sources).as("main sources found").hasSizeGreaterThan(40);
    }

    private static SourceFile parse(Path path) {
        try {
            String text = Files.readString(path);
            Matcher pkg = Pattern.compile("^package\\s+([\\w.]+);", Pattern.MULTILINE).matcher(text);
            String name = pkg.find() ? pkg.group(1) : "";
            List<String> imports = new ArrayList<>();
            Matcher m = IMPORT.matcher(text);
            while (m.find()) {
                imports.add(m.group(1));
            }
            return new SourceFile(name, path, imports);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> violations(List<String> fromPackages, List<String> forbiddenPrefixes) {
        List<String> found = new ArrayList<>();
        for (SourceFile source : sources) {
            if (fromPackages.stream().noneMatch(p -> source.pkg().equals(p) || source.pkg().startsWith(p + "."))) {
                continue;
            }
            for (String imported : source.imports()) {
                if (forbiddenPrefixes.stream().anyMatch(imported::startsWith)) {
                    found.add(MAIN.relativize(source.path()) + " imports " + imported);
                }
            }
        }
        return found;
    }

    @Test
    void domain_code_is_free_of_frameworks() {
        assertThat(violations(
                List.of("com.dh.duckstore.warehouse.domain", "com.dh.duckstore.store.domain",
                        "com.dh.duckstore.store.pricing", "com.dh.duckstore.store.packaging",
                        "com.dh.duckstore.store.lots", "com.dh.duckstore.shared.money",
                        "com.dh.duckstore.shared.enums"),
                List.of("org.springframework.", "jakarta.", "tools.jackson.", "com.fasterxml.", "java.sql.", "javax.sql.")))
                .isEmpty();
    }

    @Test
    void store_uses_the_warehouse_only_through_its_catalog_port_and_domain() {
        assertThat(violations(
                List.of("com.dh.duckstore.store"),
                List.of("com.dh.duckstore.warehouse.api.", "com.dh.duckstore.warehouse.application.",
                        "com.dh.duckstore.warehouse.infra.")))
                .isEmpty();
    }

    @Test
    void warehouse_does_not_depend_on_the_store() {
        assertThat(violations(List.of("com.dh.duckstore.warehouse"), List.of("com.dh.duckstore.store.")))
                .isEmpty();
    }

    @Test
    void controllers_do_not_touch_the_database() {
        assertThat(violations(
                List.of("com.dh.duckstore.warehouse.api", "com.dh.duckstore.store.api"),
                List.of("com.dh.duckstore.warehouse.infra.", "org.springframework.jdbc.")))
                .isEmpty();
    }

    @Test
    void the_shared_kernel_does_not_depend_on_any_module() {
        assertThat(violations(List.of("com.dh.duckstore.shared"),
                List.of("com.dh.duckstore.warehouse.", "com.dh.duckstore.store.")))
                .isEmpty();
    }
}
