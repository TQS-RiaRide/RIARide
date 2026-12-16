package com.riaride.accounts.internal.application;

import com.riaride.accounts.internal.domain.Stay;
import java.time.LocalDate;

/**
 * The stay a guest's account is linked to.
 *
 * @param ended whether it has ended today in Vila Ria, so that a new stay can be added
 */
public record CurrentStay(LocalDate checkIn, LocalDate checkOut, boolean ended) {

  static CurrentStay of(Stay stay, LocalDate today) {
    return new CurrentStay(stay.getCheckIn(), stay.getCheckOut(), stay.hasEndedOn(today));
  }
}
