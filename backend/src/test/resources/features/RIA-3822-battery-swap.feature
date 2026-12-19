@RIA-3822
Feature: Record a battery swap from a battery maintenance ticket
  As a technician, I want to record a battery swap from an assigned battery ticket,
  so that the bike's battery goes to 100 % and the bike returns to service.

  A battery ticket is either a telemetry ticket with fault code BATTERY (RIA-97) or an operator
  ticket opened as a battery ticket (RIA-92). Recording a battery swap sets the bike's battery to
  100 %, closes the ticket and returns the bike to available when no other open ticket keeps it out
  (RIA-94), making a low-battery bike bookable again (BR12, RIA-59).

  Background:
    Given a hub "Marés Centro" with an available bike "EB-951" with 15 % battery
    And the technicians "Bruno Costa" and "Carla Dias" have accounts with the technician role

  @BR12
  Scenario: Recording a battery swap on a telemetry battery ticket sets battery to 100 % and makes the bike bookable again
    Given the simulator reports a "BATTERY" fault for bike "EB-951"
    And the ticket for bike "EB-951" is assigned to technician "Bruno Costa"
    When technician "Bruno Costa" records a battery swap for bike "EB-951"
    Then the response status is 200
    And the ticket for bike "EB-951" is closed as a battery swap
    And bike "EB-951" is "available"
    And bike "EB-951" has 100 % battery
    Given a guest "Rita Almeida" with an active stay at "Marés Centro" is logged in
    When the guest lists the bikes at hub "Marés Centro"
    Then bike "EB-951" is bookable

  Scenario: Recording a battery swap on an operator battery ticket stores the optional resolution note
    Given the operator has opened a battery ticket for bike "EB-951" with the fault "Battery drained at hub"
    And the ticket for bike "EB-951" is assigned to technician "Bruno Costa"
    When technician "Bruno Costa" records a battery swap for bike "EB-951" with the note "Installed fresh pack"
    Then the response status is 200
    And the ticket for bike "EB-951" is closed as a battery swap with the note "Installed fresh pack"
    And bike "EB-951" is "available"
    And bike "EB-951" has 100 % battery

  Scenario: A non-battery ticket refuses a battery swap
    Given the operator has opened a ticket for bike "EB-951" with the fault "Flat tyre"
    And the ticket for bike "EB-951" is assigned to technician "Bruno Costa"
    When technician "Bruno Costa" records a battery swap for bike "EB-951"
    Then the response is a problem detail with status 409
    And the ticket for bike "EB-951" is open
    And bike "EB-951" is "maintenance"
    And bike "EB-951" has 15 % battery

  Scenario: A technician who is not assigned to the battery ticket cannot record a battery swap
    Given the operator has opened a battery ticket for bike "EB-951" with the fault "Battery depleted"
    And the ticket for bike "EB-951" is assigned to technician "Bruno Costa"
    When technician "Carla Dias" records a battery swap for bike "EB-951"
    Then the response is a problem detail with status 403
    And the ticket for bike "EB-951" is open
    And bike "EB-951" is "maintenance"
    And bike "EB-951" has 15 % battery

  Scenario: A closed battery ticket cannot record a second battery swap
    Given the operator has opened a battery ticket for bike "EB-951" with the fault "Battery depleted"
    And the ticket for bike "EB-951" is assigned to technician "Bruno Costa"
    And technician "Bruno Costa" has recorded a battery swap for bike "EB-951"
    When technician "Bruno Costa" records a battery swap for bike "EB-951"
    Then the response is a problem detail with status 409
    And bike "EB-951" is "available"
    And bike "EB-951" has 100 % battery

  Scenario: A resolution note longer than 500 characters refuses the battery swap
    Given the operator has opened a battery ticket for bike "EB-951" with the fault "Battery depleted"
    And the ticket for bike "EB-951" is assigned to technician "Bruno Costa"
    When technician "Bruno Costa" records a battery swap for bike "EB-951" with a note of 501 characters
    Then the response is a problem detail with status 400
    And the ticket for bike "EB-951" is open
    And bike "EB-951" is "maintenance"
    And bike "EB-951" has 15 % battery

  Scenario: A bike with another open ticket stays in maintenance after a battery swap
    Given the operator has opened a battery ticket for bike "EB-951" with the fault "Battery depleted"
    And the ticket for bike "EB-951" is assigned to technician "Bruno Costa"
    And the operator has opened a ticket for bike "EB-951" with the fault "Front light broken"
    When technician "Bruno Costa" records a battery swap for bike "EB-951"
    Then the response status is 200
    And bike "EB-951" is "maintenance"
    And bike "EB-951" has 100 % battery
