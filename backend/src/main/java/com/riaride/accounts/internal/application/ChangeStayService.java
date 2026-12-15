package com.riaride.accounts.internal.application;

import com.riaride.accounts.StayCancelled;
import com.riaride.accounts.StayShortened;
import com.riaride.accounts.internal.domain.Stay;
import com.riaride.accounts.internal.persistence.GuestRepository;
import com.riaride.accounts.internal.persistence.StayRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Checks a guest out early or cancels a stay that has not started (RIA-1147).
 *
 * <p>The stay is locked while it changes, and the other modules are told in the same transaction,
 * so the stay and the guest's pass never disagree. A stay with no signed-up guest concerns no other
 * module.
 */
@Service
public class ChangeStayService {

  private final StayRepository stays;
  private final GuestRepository guests;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  /** Creates the service with its collaborators; the clock gives today's date in Vila Ria. */
  public ChangeStayService(
      StayRepository stays, GuestRepository guests, ApplicationEventPublisher events, Clock clock) {
    this.stays = stays;
    this.guests = guests;
    this.events = events;
    this.clock = clock;
  }

  /**
   * Makes today the check-out day of a stay in progress (BR9).
   *
   * @param stayId the stay
   * @param manager who asks, which decides at which hotels they may
   * @return the stay, with its new check-out date
   * @throws StayNotFoundException when no stay has the id
   * @throws HotelAccessDeniedException when the stay is at a hotel the manager does not manage
   * @throws com.riaride.accounts.internal.domain.StayNotInProgressException when the stay has not
   *     started, has ended or was cancelled
   */
  @Transactional
  public Stay checkOut(UUID stayId, StayRegistrar manager) {
    var stay = managed(stayId, manager);
    if (stay.checkOutOn(LocalDate.now(clock))) {
      guests
          .findByStayId(stayId)
          .ifPresent(
              guest -> events.publishEvent(new StayShortened(guest.getId(), stay.getCheckOut())));
    }
    return stay;
  }

  /**
   * Cancels a stay before its check-in day: its code no longer works (BR1).
   *
   * @param stayId the stay
   * @param manager who asks, which decides at which hotels they may
   * @return the cancelled stay
   * @throws StayNotFoundException when no stay has the id
   * @throws HotelAccessDeniedException when the stay is at a hotel the manager does not manage
   * @throws com.riaride.accounts.internal.domain.StayAlreadyStartedException when the check-in day
   *     has come
   * @throws com.riaride.accounts.StayHasPassException when the guest already bought a pass
   */
  @Transactional
  public Stay cancel(UUID stayId, StayRegistrar manager) {
    var stay = managed(stayId, manager);
    if (stay.cancelOn(LocalDate.now(clock))) {
      guests
          .findByStayId(stayId)
          .ifPresent(guest -> events.publishEvent(new StayCancelled(guest.getId())));
    }
    return stay;
  }

  private Stay managed(UUID stayId, StayRegistrar manager) {
    var stay = stays.findByIdForUpdate(stayId).orElseThrow(StayNotFoundException::new);
    if (!manager.canRegisterAt(stay.getHotelId())) {
      throw new HotelAccessDeniedException();
    }
    return stay;
  }
}
