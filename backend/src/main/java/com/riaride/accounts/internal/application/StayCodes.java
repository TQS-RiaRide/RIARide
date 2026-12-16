package com.riaride.accounts.internal.application;

import com.riaride.accounts.StayNotStartedException;
import com.riaride.accounts.internal.domain.Stay;
import com.riaride.accounts.internal.domain.StayAlreadyEndedException;
import com.riaride.accounts.internal.domain.StayCode;
import com.riaride.accounts.internal.persistence.GuestRepository;
import com.riaride.accounts.internal.persistence.StayRepository;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;

// The one rule for a typed stay code, at sign-up (RIA-51) and when a returning guest adds a stay
// (RIA-1142): it names an active stay that no account uses.
final class StayCodes {

  private StayCodes() {}

  // The code is compared regardless of case and surrounding spaces. Malformed, unknown and already
  // used codes fail the same way (InvalidStayCodeException).
  static Stay usableStay(
      StayRepository stays, GuestRepository guests, String typedCode, LocalDate today) {
    var stay =
        parse(typedCode).flatMap(stays::findByStayCode).orElseThrow(InvalidStayCodeException::new);
    if (stay.hasEndedOn(today)) {
      throw new StayAlreadyEndedException();
    }
    if (!stay.hasStartedOn(today)) {
      throw new StayNotStartedException(stay.getCheckIn());
    }
    if (guests.existsByStayId(stay.getId())) {
      throw new InvalidStayCodeException();
    }
    return stay;
  }

  private static Optional<StayCode> parse(String typedCode) {
    try {
      return Optional.of(new StayCode(typedCode.strip().toUpperCase(Locale.ROOT)));
    } catch (IllegalArgumentException malformed) {
      return Optional.empty();
    }
  }
}
