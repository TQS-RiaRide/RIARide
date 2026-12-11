package com.riaride.accounts.internal.application;

import com.riaride.accounts.StayNotStartedException;
import com.riaride.accounts.internal.domain.CurrentStayNotEndedException;
import com.riaride.accounts.internal.domain.Guest;
import com.riaride.accounts.internal.domain.Stay;
import com.riaride.accounts.internal.domain.StayAlreadyEndedException;
import com.riaride.accounts.internal.persistence.GuestRepository;
import com.riaride.accounts.internal.persistence.StayRepository;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.stereotype.Service;

/**
 * Lets a returning guest add the stay of their new visit to the account they already have
 * (RIA-1142, BR1). Their passes and trips belong to the account, so they stay with it.
 *
 * <p>Not transactional on purpose: saveAndFlush commits the change, so the one-account-per-stay
 * constraint surfaces here when two accounts claim a code at once.
 */
@Service
public class AddStayService {

  private final StayRepository stays;
  private final GuestRepository guests;
  private final Clock clock;

  /** Creates the service with its repositories; the clock gives today's date. */
  public AddStayService(StayRepository stays, GuestRepository guests, Clock clock) {
    this.stays = stays;
    this.guests = guests;
    this.clock = clock;
  }

  /**
   * Returns the stay the user's account is linked to.
   *
   * @throws GuestAccountNotFoundException when the user has no guest account
   */
  public CurrentStay currentStay(String keycloakId) {
    return CurrentStay.of(stayOf(guest(keycloakId)), LocalDate.now(clock));
  }

  /**
   * Links the user's account to the stay whose code they typed. The current stay is checked first,
   * so a guest who is still staying cannot use this to try codes.
   *
   * @return the account's new stay
   * @throws GuestAccountNotFoundException when the user has no guest account
   * @throws CurrentStayNotEndedException when the account's stay has not ended
   * @throws InvalidStayCodeException when the code is malformed, unknown or already used
   * @throws StayAlreadyEndedException when the new stay has ended
   * @throws StayNotStartedException before the new stay's check-in day
   */
  public CurrentStay addStay(String keycloakId, String typedCode) {
    var today = LocalDate.now(clock);
    var guest = guest(keycloakId);
    if (!stayOf(guest).hasEndedOn(today)) {
      throw new CurrentStayNotEndedException();
    }
    var next = StayCodes.usableStay(stays, guests, typedCode, today);
    guest.moveTo(next.getId());
    guests.saveAndFlush(guest);
    return CurrentStay.of(next, today);
  }

  private Guest guest(String keycloakId) {
    return guests.findByKeycloakId(keycloakId).orElseThrow(GuestAccountNotFoundException::new);
  }

  private Stay stayOf(Guest guest) {
    return stays
        .findById(guest.getStayId())
        .orElseThrow(() -> new IllegalStateException("A guest account has no stay"));
  }
}
