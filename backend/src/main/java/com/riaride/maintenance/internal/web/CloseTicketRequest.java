package com.riaride.maintenance.internal.web;

// What the technician repaired, at most 500 characters, and whether the damage is the guest's
// fault, which withholds the guest's deposit (RIA-114); both optional, as is the body (RIA-1145).
// Damage can be attributed only on a ticket linked to a guest's pass.
record CloseTicketRequest(String resolutionNote, Boolean damageAttributedToGuest) {

  boolean damageAttributed() {
    return Boolean.TRUE.equals(damageAttributedToGuest);
  }
}
