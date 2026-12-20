package com.riaride;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): business rules live in the domain, so the domain knows neither the web
// layer that calls it nor the persistence layer that stores it (CLAUDE.md, code style). The
// application layer may use the domain and persistence ports, but never the controllers.
// ModularityTests checks the boundaries between modules; these rules check the layers inside each.
class LayeringTests {

  private static final JavaClasses CLASSES =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .importPackages("com.riaride");

  @Test
  void theDomainDoesNotDependOnTheWebLayer() {
    noClasses()
        .that()
        .resideInAPackage("com.riaride..internal.domain..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("com.riaride..internal.web..")
        .check(CLASSES);
  }

  @Test
  void theDomainDoesNotDependOnThePersistenceLayer() {
    noClasses()
        .that()
        .resideInAPackage("com.riaride..internal.domain..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("com.riaride..internal.persistence..")
        .check(CLASSES);
  }

  @Test
  void theApplicationLayerDoesNotDependOnTheWebLayer() {
    noClasses()
        .that()
        .resideInAPackage("com.riaride..internal.application..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("com.riaride..internal.web..")
        .check(CLASSES);
  }

  @Test
  void thePersistenceLayerDoesNotDependOnTheWebLayer() {
    noClasses()
        .that()
        .resideInAPackage("com.riaride..internal.persistence..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("com.riaride..internal.web..")
        .check(CLASSES);
  }
}
