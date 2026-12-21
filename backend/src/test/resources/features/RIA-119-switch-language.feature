@RIA-119
Feature: Language preference support
  As a guest or staff member, I want the platform to accept my chosen UI language (Portuguese or
  English), so that my account and messages match my preference.

  The browser language switcher itself is verified end to end in e2e/tests/switch-language.spec.ts.
  These scenarios verify the backend contract for the locale field accepted at guest sign-up.

  Scenario Outline: A guest signs up with a supported language
    Given a stay at "Marés Centro" for guest "Rita Almeida" from "2026-11-28" to "2026-12-02"
    And today is "2026-11-30"
    When a guest signs up with email "<email>", password "Sunny-Ria-2026", that stay code and locale "<locale>"
    Then the response status is 201
    And the response field "locale" is "<locale>"
    And an account exists for "<email>" linked to that stay

    Examples:
      | email                         | locale |
      | rita.pt@example.test          | pt     |
      | rita.en@example.test          | en     |

  Scenario: An unsupported locale is rejected at sign-up
    Given a stay at "Marés Centro" for guest "Rita Almeida" from "2026-11-28" to "2026-12-02"
    And today is "2026-11-30"
    When a guest signs up with email "rita.fr@example.test", password "Sunny-Ria-2026", that stay code and locale "fr"
    Then the response is a problem detail with status 400
    And no account exists for "rita.fr@example.test"
