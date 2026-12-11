@RIA-1145
Feature: The technician sees where the bike is and what was repaired
  As a technician, I want to know which hub the bike is at and what was repaired before,
  so that I can do the job from the app.

  Background:
    Given a hub "Marés Centro" with these bikes:
      | code   | status    | battery |
      | EB-911 | available | 80      |
      | EB-912 | available | 75      |
    And the technicians "Bruno Costa" and "Carla Dias" have accounts with the technician role
    And the operator has opened a ticket for bike "EB-911" with the fault "Chain keeps slipping"
    And the ticket for bike "EB-911" is assigned to technician "Bruno Costa"

  Scenario: An open ticket shows the hub of its bike
    When technician "Bruno Costa" lists their open tickets
    Then the response status is 200
    And the listed ticket for bike "EB-911" shows the hub "Marés Centro"

  Scenario: An open ticket says when its bike has no hub
    Given bike "EB-911" was retired
    When technician "Bruno Costa" lists their open tickets
    Then the response status is 200
    And the listed ticket for bike "EB-911" shows no hub

  Scenario: A ticket closed with a resolution note is listed with its close date and note
    Given technician "Bruno Costa" has closed the ticket for bike "EB-911" with the note "Replaced the chain"
    When technician "Bruno Costa" lists their closed tickets
    Then the response status is 200
    And the listed ticket for bike "EB-911" has the time it was closed and the note "Replaced the chain"

  Scenario: The resolution note is optional
    Given technician "Bruno Costa" has closed the ticket for bike "EB-911"
    When technician "Bruno Costa" lists their closed tickets
    Then the response status is 200
    And the listed ticket for bike "EB-911" has the time it was closed and no note

  Scenario: A resolution note longer than 500 characters closes nothing
    When technician "Bruno Costa" closes the ticket for bike "EB-911" with a note of 501 characters
    Then the response is a problem detail with status 400
    And the ticket for bike "EB-911" is open
    And bike "EB-911" is "maintenance"

  Scenario: A technician lists only their own closed tickets
    Given technician "Bruno Costa" has closed the ticket for bike "EB-911"
    When technician "Carla Dias" lists their closed tickets
    Then the response status is 200
    And no ticket for bike "EB-911" is listed

  Scenario: The operator lists every closed ticket, the last one closed first
    Given the operator has opened a ticket for bike "EB-912" with the fault "Flat tyre"
    And the ticket for bike "EB-912" is assigned to technician "Carla Dias"
    And technician "Bruno Costa" has closed the ticket for bike "EB-911"
    And technician "Carla Dias" has closed the ticket for bike "EB-912"
    When the operator lists the closed tickets
    Then the response status is 200
    And the listed tickets are for bikes "EB-912" and "EB-911", in that order
