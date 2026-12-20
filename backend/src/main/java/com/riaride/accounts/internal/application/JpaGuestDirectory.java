package com.riaride.accounts.internal.application;

import com.riaride.accounts.ActiveGuest;
import com.riaride.accounts.GuestDirectory;
import com.riaride.accounts.StayNotStartedException;
import com.riaride.accounts.internal.domain.Stay;
import com.riaride.accounts.internal.persistence.GuestRepository;
import com.riaride.accounts.internal.persistence.StayRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class JpaGuestDirectory implements GuestDirectory {

  private final GuestRepository guests;
  private final StayRepository stays;
  private final Clock clock;

  JpaGuestDirectory(GuestRepository guests, StayRepository stays, Clock clock) {
    this.guests = guests;
    this.stays = stays;
    this.clock = clock;
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<ActiveGuest> findActiveGuest(String keycloakId) {
    var today = LocalDate.now(clock);
    return guests
        .findByKeycloakId(keycloakId)
        .flatMap(guest ->
            stays
                .findById(guest.getStayId())
                .filter(stay -> !stay.hasEndedOn(today))
                .map(stay -> activeGuest(guest.getId(), stay, today)));
  }

  private static ActiveGuest activeGuest(UUID guestId, Stay stay, LocalDate today) {
    if (!stay.hasStartedOn(today)) {
      throw new StayNotStartedException(stay.getCheckIn());
    }
    return new ActiveGuest(guestId, stay.getId(), stay.getHotelId(), stay.getCheckOut());
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Optional<LocalDate> holdCheckOut(UUID guestId) {
    var today = LocalDate.now(clock);
    return guests
        .findById(guestId)
        .flatMap(guest -> stays.findByIdForShare(guest.getStayId()))
        .filter(stay -> !stay.hasEndedOn(today))
        .map(stay -> stay.getCheckOut());
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<UUID> findGuestId(String keycloakId) {
    return guests.findByKeycloakId(keycloakId).map(guest -> guest.getId());
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<UUID> findStayHotelId(String keycloakId) {
    return guests
        .findByKeycloakId(keycloakId)
        .flatMap(guest -> stays.findById(guest.getStayId()))
        .map(stay -> stay.getHotelId());
  }
}
