package com.riaride.trips.internal.web;

import com.riaride.fleet.HubWithoutFreeSlotException;
import com.riaride.fleet.UnknownHubException;
import com.riaride.fleet.VehicleBatteryTooLowException;
import com.riaride.fleet.VehicleNotBookableException;
import com.riaride.fleet.VehicleNotFoundException;
import com.riaride.trips.internal.application.NoActiveStayException;
import com.riaride.trips.internal.application.NoUsablePassException;
import com.riaride.trips.internal.application.ProblemAlreadyReportedException;
import com.riaride.trips.internal.application.ProblemNotReportableException;
import com.riaride.trips.internal.application.ReservationAlreadyHeldException;
import com.riaride.trips.internal.application.ReservationHeldForAnotherBikeException;
import com.riaride.trips.internal.application.TripAlreadyInProgressException;
import com.riaride.trips.internal.application.TripNotInProgressException;
import com.riaride.trips.internal.application.VehicleTypeNotAllowedException;
import com.riaride.trips.internal.persistence.ViolatedConstraint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Maps the refusals of starting a trip (RIA-54), ending it (RIA-55) and booking a bike (RIA-90)
// to RFC 9457 problem details. When two starts run at the same time, a unique index refuses the
// second one; it gets the same answer as the check that refuses it in the usual case. A full hub
// lists the nearest hubs with a free slot in the nearbyHubs extension member (BR10). Details never
// repeat the SQL message, which holds ids and values.
@RestControllerAdvice(assignableTypes = {TripController.class, ReservationController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
class TripProblemHandler {

  private static final Logger log = LoggerFactory.getLogger(TripProblemHandler.class);

  static final String TRIP_ACTIVE_PER_PASS = "uq_trip_active_per_pass";
  static final String RESERVATION_ACTIVE_PER_PASS = "uq_reservation_active_per_pass";
  static final String RESERVATION_ACTIVE_PER_VEHICLE = "uq_reservation_active_per_vehicle";

  @ExceptionHandler(TripAlreadyInProgressException.class)
  ProblemDetail tripAlreadyInProgress(TripAlreadyInProgressException exception) {
    return problem(HttpStatus.CONFLICT, "Trip already in progress", exception.getMessage());
  }

  @ExceptionHandler(ReservationHeldForAnotherBikeException.class)
  ProblemDetail reservationHeldForAnotherBike(ReservationHeldForAnotherBikeException exception) {
    return problem(
        HttpStatus.CONFLICT, "Reservation held for another bike", exception.getMessage());
  }

  @ExceptionHandler(VehicleNotBookableException.class)
  ProblemDetail bikeNotAvailable(VehicleNotBookableException exception) {
    return problem(HttpStatus.CONFLICT, "Bike not available", exception.getMessage());
  }

  // Its own title, so the web app can say the battery is the reason (RIA-1156).
  @ExceptionHandler(VehicleBatteryTooLowException.class)
  ProblemDetail batteryTooLow(VehicleBatteryTooLowException exception) {
    return problem(HttpStatus.CONFLICT, "Battery too low", exception.getMessage());
  }

  // BR14: the guest's hotel does not allow this vehicle type.
  @ExceptionHandler(VehicleTypeNotAllowedException.class)
  ProblemDetail vehicleTypeNotAllowed(VehicleTypeNotAllowedException exception) {
    return problem(HttpStatus.CONFLICT, "Vehicle type not allowed", exception.getMessage());
  }

  @ExceptionHandler(VehicleNotFoundException.class)
  ProblemDetail bikeNotFound(VehicleNotFoundException exception) {
    return problem(HttpStatus.NOT_FOUND, "Bike not found", exception.getMessage());
  }

  // A refusal because of the state of the guest's pass, so 409: 403 is kept for a role that may
  // not call the endpoint (Product Owner answer on RIA-142).
  @ExceptionHandler(NoUsablePassException.class)
  ProblemDetail noValidPass(NoUsablePassException exception) {
    return problem(HttpStatus.CONFLICT, "No valid pass", exception.getMessage());
  }

  @ExceptionHandler(NoActiveStayException.class)
  ProblemDetail noActiveStay(NoActiveStayException exception) {
    return problem(HttpStatus.FORBIDDEN, "No active stay", exception.getMessage());
  }

  @ExceptionHandler(TripNotInProgressException.class)
  ProblemDetail tripNotInProgress(TripNotInProgressException exception) {
    return problem(HttpStatus.CONFLICT, "Trip not in progress", exception.getMessage());
  }

  // BR10: the trip continues, and the guest is told where the nearest free slots are.
  @ExceptionHandler(HubWithoutFreeSlotException.class)
  ProblemDetail hubFull(HubWithoutFreeSlotException exception) {
    var problem = problem(HttpStatus.CONFLICT, "Hub full", exception.getMessage());
    problem.setProperty("nearbyHubs", exception.nearbyHubs());
    return problem;
  }

  @ExceptionHandler(UnknownHubException.class)
  ProblemDetail hubNotFound(UnknownHubException exception) {
    return problem(HttpStatus.NOT_FOUND, "Hub not found", exception.getMessage());
  }

  @ExceptionHandler(ReservationAlreadyHeldException.class)
  ProblemDetail reservationAlreadyHeld(ReservationAlreadyHeldException exception) {
    return problem(HttpStatus.CONFLICT, "Booking already held", exception.getMessage());
  }

  @ExceptionHandler(ReservationNotFoundException.class)
  ProblemDetail reservationNotFound(ReservationNotFoundException exception) {
    return problem(HttpStatus.NOT_FOUND, "Booking not found", exception.getMessage());
  }

  @ExceptionHandler(ProblemNotReportableException.class)
  ProblemDetail problemNotReportable(ProblemNotReportableException exception) {
    return problem(HttpStatus.CONFLICT, "Problem not reportable", exception.getMessage());
  }

  @ExceptionHandler(ProblemAlreadyReportedException.class)
  ProblemDetail problemAlreadyReported(ProblemAlreadyReportedException exception) {
    return problem(HttpStatus.CONFLICT, "Problem already reported", exception.getMessage());
  }

  @ExceptionHandler(TripNotFoundException.class)
  ProblemDetail tripNotFound(TripNotFoundException exception) {
    return problem(HttpStatus.NOT_FOUND, "Trip not found", exception.getMessage());
  }

  // A concurrent start passed the checks and was refused by a unique index. Any other constraint,
  // from a start or a booking (BookBikeService passes it on), is unexpected: a 500, so it is not
  // mistaken for a conflict the guest can resolve.
  @ExceptionHandler(DataIntegrityViolationException.class)
  ProblemDetail dataIntegrityViolation(DataIntegrityViolationException exception) {
    var constraint = ViolatedConstraint.of(exception).orElse(null);
    log.warn("Trip start or booking rejected by database constraint {}", constraint);
    if (TRIP_ACTIVE_PER_PASS.equalsIgnoreCase(constraint)
        || RESERVATION_ACTIVE_PER_PASS.equalsIgnoreCase(constraint)) {
      return tripAlreadyInProgress(new TripAlreadyInProgressException());
    }
    if (RESERVATION_ACTIVE_PER_VEHICLE.equalsIgnoreCase(constraint)) {
      return bikeNotAvailable(new VehicleNotBookableException());
    }
    return problem(
        HttpStatus.INTERNAL_SERVER_ERROR,
        "Internal Server Error",
        "The trip or booking could not be saved right now. Try again later.");
  }

  private static ProblemDetail problem(HttpStatus status, String title, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(title);
    return problem;
  }
}
