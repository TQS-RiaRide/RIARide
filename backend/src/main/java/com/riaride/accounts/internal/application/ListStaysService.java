package com.riaride.accounts.internal.application;

import com.riaride.accounts.internal.domain.Stay;
import com.riaride.accounts.internal.persistence.StayRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lists the stays that have not ended, for the hotel backoffice (RIA-1106), so a stay registered on
 * any device shows.
 */
@Service
public class ListStaysService {

  private final StayRepository stays;
  private final Clock clock;

  /** Creates the service; the clock gives today's date in Vila Ria. */
  public ListStaysService(StayRepository stays, Clock clock) {
    this.stays = stays;
    this.clock = clock;
  }

  /**
   * Lists the stays that have not ended (BR1), newest check-in first.
   *
   * @param viewer who asks: an admin sees every hotel's stays, a hotel manager their hotel's, and a
   *     manager whose account has no hotel sees none
   * @return the stays, with their codes
   */
  @Transactional(readOnly = true)
  public List<Stay> current(StayRegistrar viewer) {
    var today = LocalDate.now(clock);
    if (viewer.isAdmin()) {
      return stays.findCurrent(today);
    }
    if (viewer.managedHotelId() == null) {
      return List.of();
    }
    return stays.findCurrentAtHotel(viewer.managedHotelId(), today);
  }
}
