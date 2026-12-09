@RIA-119
Feature: Switch language
  As a foreign guest, I want to use RiaRide in English so that I understand all the information.

  Scenario: A guest chooses English on the home page
    Given a guest whose browser is in Portuguese opens the home page
    When the guest chooses English
    Then all the texts on the page are shown in English
    And no translation key is shown

  Scenario: The home page has no serious accessibility violation in either language
    Given a guest whose browser is in Portuguese opens the home page
    Then the page has no serious accessibility violation
    When the guest chooses English
    Then the page has no serious accessibility violation
