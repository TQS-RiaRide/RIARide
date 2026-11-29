package com.riaride;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;

// Unit test (Surefire): the Flyway migrations follow the naming rule of the architecture document
// (section 6, Migration rules), V<n>__<module>_<change>.sql, and no version is used twice. Flyway
// would refuse a duplicate only when the backend starts; this fails the build at once, before the
// integration tests. That every migration applies on PostgreSQL is checked by the integration
// tests, which all start from them.
class MigrationFilesTest {

  private static final Pattern NAME = Pattern.compile("V(\\d+)__([a-z][a-z0-9_]*)\\.sql");

  // Tables a library owns keep the library's name as the whole description.
  private static final Set<String> LIBRARY_TABLES = Set.of("event_publication");

  // A migration file, read once: its name, and its version and description when the name matches.
  private record Migration(Path path, String name, Integer version, String description) {

    static Migration of(Path path) {
      var name = path.getFileName().toString();
      var matcher = NAME.matcher(name);
      return matcher.matches()
          ? new Migration(path, name, Integer.parseInt(matcher.group(1)), matcher.group(2))
          : new Migration(path, name, null, null);
    }

    boolean isWellNamed() {
      return version != null;
    }
  }

  private static List<Migration> migrations;

  // The application modules as Spring Modulith finds them, so a new module needs no edit here.
  private static Set<String> modules;

  @BeforeAll
  static void readMigrations() throws IOException, URISyntaxException {
    var folder =
        Path.of(
            Objects.requireNonNull(
                    MigrationFilesTest.class.getClassLoader().getResource("db/migration"),
                    "db/migration is not on the classpath")
                .toURI());
    try (Stream<Path> files = Files.list(folder)) {
      migrations = files.filter(Files::isRegularFile).sorted().map(Migration::of).toList();
    }
    modules =
        ApplicationModules.of(RiaRideApplication.class).stream()
            .map(ApplicationModule::getName)
            .collect(Collectors.toSet());
  }

  // <module>_<change>: a bare module name has no change. Only a library table is a whole name.
  private static boolean startsWithItsOwner(String description) {
    return LIBRARY_TABLES.contains(description)
        || modules.stream().anyMatch(module -> description.startsWith(module + "_"));
  }

  @Requirement("RIA-101")
  @Test
  void shouldNameEveryMigrationByItsVersionModuleAndChange() {
    assertThat(modules).contains("fleet", "passes", "trips");
    assertThat(migrations).isNotEmpty();
    assertThat(migrations)
        .allSatisfy(migration -> {
          assertThat(migration.isWellNamed())
              .as("%s is named V<n>__<module>_<change>.sql", migration.name())
              .isTrue();
          assertThat(startsWithItsOwner(migration.description()))
              .as("%s starts with the module that owns the table", migration.name())
              .isTrue();
        });
  }

  // Two pull requests that pick the same number would otherwise meet only at startup.
  @Requirement("RIA-101")
  @Test
  void shouldUseEachVersionOnce() {
    var byVersion =
        migrations.stream()
            .filter(Migration::isWellNamed)
            .collect(
                Collectors.groupingBy(
                    Migration::version, Collectors.mapping(Migration::name, Collectors.toList())));

    assertThat(byVersion.values())
        .as("migrations sharing a version")
        .allSatisfy(names -> assertThat(names).hasSize(1));
  }

  // A file with only comments (a "-- TODO") is as empty as a blank one.
  @Requirement("RIA-101")
  @Test
  void shouldHaveNoEmptyMigration() throws IOException {
    for (var migration : migrations) {
      var statements =
          Files.readString(migration.path())
              .lines()
              .map(String::strip)
              .filter(line -> !line.isEmpty() && !line.startsWith("--"))
              .count();
      assertThat(statements).as("%s has statements", migration.name()).isPositive();
    }
  }
}
