package com.riaride.trips.internal.web;

// No booking with this id belongs to the guest's pass (RIA-90), or the guest holds no booking now
// (RIA-1137): one problem, "Booking not found", with a detail that fits the request.
class ReservationNotFoundException extends RuntimeException {

  ReservationNotFoundException() {
    this("No booking of yours has this id.");
  }

  private ReservationNotFoundException(String detail) {
    super(detail);
  }

  // For GET /reservations/current, which names no id.
  static ReservationNotFoundException noCurrentBooking() {
    return new ReservationNotFoundException("You have no active booking.");
  }
}
