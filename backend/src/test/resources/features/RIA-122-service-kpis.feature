@RIA-122 @wip
Feature: See the service KPIs
  As a hotel manager, I want to see utilization, availability against the SLA,
  trips per day and time to repair, so that I can assess the operator.

  # Draft, waiting for Product Owner approval (QA Manual 4.1); @wip keeps it out of CucumberIT.
  # A trip counts for the hotel of the hub it ended at; a bike for the hotel of the hub it is docked at.
  # The month is a calendar month in Europe/Lisbon; the availability target is 95 %.

  Background:
    Given today is 15 November 2026
    And a hub "Marés Salinas" with available bikes "EB-401" and "EB-402"

  Scenario: The manager sees last month's four indicators for their hotel
    Given in October 2026 there were 62 trips ending at hub "Marés Salinas" lasting 1 hour each
    And in October 2026 bike "EB-401" was out of service for 72 hours on a ticket resolved after 72 hours
    When the hotel manager of "Marés Salinas" opens the KPIs
    Then they see the KPIs of October 2026 for "Marés Salinas" only
    And the utilization is 4.2 %
    And the availability is 95.2 %, not below the SLA of 95 %
    And the trips per day are 2.0
    And the average time to repair is 72.0 hours

  Scenario: A month with no trips and no tickets gives zero, not an error
    When the hotel manager of "Marés Salinas" opens the KPIs
    Then they see the KPIs of October 2026 for "Marés Salinas" only
    And the utilization is 0.0 %
    And the trips per day are 0.0
    And the average time to repair is 0.0 hours
