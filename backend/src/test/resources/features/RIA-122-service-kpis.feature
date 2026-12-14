@RIA-122
Feature: Service KPIs
  As a hotel manager, I want to see utilization, availability against the SLA, trips per day and
  time to repair, so that I can assess the operator.

  The KPIs are for the previous calendar month unless another is chosen (RIA-1151), per hotel: the trips that started at the hotel's
  hubs and the tickets for bikes docked at them (Product Owner decision, RIA-127):

  - utilization: trip time divided by the time the bikes were in the fleet (not retired or
    deactivated);
  - availability against the SLA: the share of the tickets closed in the month that were closed
    within their 24-hour deadline (RIA-95), and 100 % when no ticket was closed, since none was late
    (Product Owner decision, RIA-1131);
  - trips per day: the trips started in the month divided by the days in the month;
  - time to repair: the average time from opening to closing of the tickets closed in the month.

  Background:
    Given it is "1 December 2026, 10:00" in Vila Ria
    And a hub "Marés Centro" with capacity 10 and 0 bikes docked
    And a hub "Marés Praia" with capacity 10 and 0 bikes docked
    And the hotel manager of "Marés Centro" is logged in

  Scenario: The manager sees last month's four indicators for their hotel
    Given hub "Marés Centro" had 3 bikes in the fleet for the whole of November 2026
    And 72 trips of 3 hours started at hub "Marés Centro" in November 2026
    And 30 trips of 1 hour started at hub "Marés Praia" in November 2026
    And these tickets for bikes of hub "Marés Centro" were closed in November 2026:
      | opened                  | closed                  |
      | 3 November 2026, 09:00  | 3 November 2026, 11:00  |
      | 10 November 2026, 09:00 | 10 November 2026, 13:00 |
      | 17 November 2026, 09:00 | 17 November 2026, 15:00 |
      | 24 November 2026, 09:00 | 25 November 2026, 15:00 |
    When the manager opens the service KPIs
    Then the response status is 200
    And the KPIs of "Marés Centro" for November 2026 are:
      | utilization                  | 10.0 % |
      | availability against the SLA | 75.0 % |
      | trips per day                | 2.4    |
      | average time to repair       | 10.5 h |

  Scenario: Only the trips that started last month count
    Given hub "Marés Centro" had 3 bikes in the fleet for the whole of November 2026
    And a trip of 2 hours started at hub "Marés Centro" at "31 October 2026, 23:30"
    And a trip of 2 hours started at hub "Marés Centro" at "30 November 2026, 23:30"
    And a trip of 2 hours started at hub "Marés Centro" at "1 December 2026, 00:30"
    When the manager opens the service KPIs
    Then the response status is 200
    And the KPIs of "Marés Centro" for November 2026 count 1 trip

  Scenario: A month with no trips and no tickets gives zero, and full availability, not an error
    Given hub "Marés Centro" had 3 bikes in the fleet for the whole of November 2026
    When the manager opens the service KPIs
    Then the response status is 200
    And the KPIs of "Marés Centro" for November 2026 are:
      | utilization                  | 0.0 %   |
      | availability against the SLA | 100.0 % |
      | trips per day                | 0.0     |
      | average time to repair       | 0.0 h   |

  @RIA-1151
  Scenario: The manager sees the current month so far
    Given hub "Marés Centro" had 3 bikes in the fleet for the whole of November 2026
    And a trip of 2 hours started at hub "Marés Centro" at "30 November 2026, 12:00"
    And a trip of 2 hours started at hub "Marés Centro" at "1 December 2026, 00:30"
    When the manager opens the service KPIs of December 2026
    Then the response status is 200
    And the KPIs of "Marés Centro" for December 2026 count 1 trip

  Scenario: A guest cannot open the service KPIs
    Given a user "Rita Almeida" with the "guest" role is logged in
    When the user opens the service KPIs
    Then the response is a problem detail with status 403
