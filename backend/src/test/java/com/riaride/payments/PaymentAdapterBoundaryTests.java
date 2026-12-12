package com.riaride.payments;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): the platform reaches the payment provider only through the payment port,
// and only the Stripe adapter knows Stripe (guidelines 3 and 4: the payment gateway is behind an
// adapter). Replacing Stripe then means replacing payments.internal.stripe, with no change to the
// passes, trips or ledger code. ModularityTests checks the boundaries between modules; these rules
// check the boundary inside this one, as TelemetryAdapterBoundaryTests does for MQTT.
class PaymentAdapterBoundaryTests {

  private static final String STRIPE_ADAPTER_PACKAGE = "com.riaride.payments.internal.stripe";
  private static final String STRIPE_ADAPTER = STRIPE_ADAPTER_PACKAGE + "..";

  private static final JavaClasses CLASSES =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .importPackages("com.riaride");

  // The SDK's types, including its exceptions, stay inside the adapter: the rest of the platform
  // sees PaymentException and its two subtypes.
  @Test
  void onlyTheStripeAdapterUsesTheStripeSdk() {
    noClasses()
        .that()
        .resideOutsideOfPackage(STRIPE_ADAPTER)
        .should()
        .dependOnClassesThat()
        .resideInAPackage("com.stripe..")
        .check(CLASSES);
  }

  @Test
  void nothingOutsideTheAdapterKnowsTheAdapter() {
    noClasses()
        .that()
        .resideOutsideOfPackage(STRIPE_ADAPTER)
        .should()
        .dependOnClassesThat()
        .resideInAPackage(STRIPE_ADAPTER)
        .check(CLASSES);
  }

  // The adapter talks to the provider and nothing else: what is recorded about a payment is the
  // ledger's business, so another gateway cannot skip or change it.
  @Test
  void theStripeAdapterDoesNotTouchTheLedger() {
    noClasses()
        .that()
        .resideInAPackage(STRIPE_ADAPTER)
        .should()
        .dependOnClassesThat()
        .resideInAPackage("com.riaride.payments.internal.ledger..")
        .check(CLASSES);
  }

  @Test
  void theStripeAdapterDoesNotKnowTheModulesThatPay() {
    noClasses()
        .that()
        .resideInAPackage(STRIPE_ADAPTER)
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage("com.riaride.passes..", "com.riaride.trips..", "com.riaride.accounts..")
        .check(CLASSES);
  }

  @Test
  void theGatewayAdapterImplementsThePaymentPort() {
    classes()
        .that()
        .resideInAPackage(STRIPE_ADAPTER)
        .and()
        .haveSimpleNameEndingWith("Gateway")
        .should()
        .implement(PaymentGateway.class)
        .check(CLASSES);
  }
}
