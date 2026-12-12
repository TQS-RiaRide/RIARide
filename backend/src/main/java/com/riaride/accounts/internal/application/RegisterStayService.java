package com.riaride.accounts.internal.application;

import com.riaride.accounts.internal.domain.Stay;
import com.riaride.accounts.internal.domain.StayCode;
import com.riaride.accounts.internal.domain.StayCodeGenerator;
import com.riaride.accounts.internal.persistence.HotelRepository;
import com.riaride.accounts.internal.persistence.StayRepository;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Registers a guest's stay and issues its stay code. */
@Service
public class RegisterStayService {

  static final int MAX_CODE_ATTEMPTS = 5;

  private final HotelRepository hotels;
  private final StayRepository stays;
  private final StayCodeGenerator codes;
  private final Clock clock;

  /** Creates the service with its collaborators; the clock gives today's date. */
  public RegisterStayService(
      HotelRepository hotels, StayRepository stays, StayCodeGenerator codes, Clock clock) {
    this.hotels = hotels;
    this.stays = stays;
    this.codes = codes;
    this.clock = clock;
  }

  /**
   * Registers a stay and gives it a stay code that no other stay has.
   *
   * @param command the hotel, guest name and dates of the stay
   * @param registrar who registers the stay, which decides at which hotels they may
   * @return the stored stay, with its code
   * @throws HotelAccessDeniedException when the registrar may not register stays at the hotel
   * @throws HotelNotFoundException when no hotel has the command's hotel id
   * @throws com.riaride.accounts.internal.domain.InvalidStayDatesException when check-out is not
   *     after check-in
   * @throws com.riaride.accounts.internal.domain.StayAlreadyEndedException when the check-out date
   *     is before today
   * @throws StayCodeUnavailableException when every code generated in {@code MAX_CODE_ATTEMPTS}
   *     attempts is already taken
   */
  @Transactional
  public Stay register(RegisterStayCommand command, StayRegistrar registrar) {
    if (!registrar.canRegisterAt(command.hotelId())) {
      throw new HotelAccessDeniedException();
    }
    if (!hotels.existsById(command.hotelId())) {
      throw new HotelNotFoundException(command.hotelId());
    }
    var stay =
        Stay.register(
            command.hotelId(),
            command.guestName(),
            freeCode(),
            command.checkIn(),
            command.checkOut(),
            LocalDate.now(clock));
    return stays.save(stay);
  }

  // The unique constraint on stay_code is the final guard against a concurrent duplicate.
  private StayCode freeCode() {
    for (int attempt = 0; attempt < MAX_CODE_ATTEMPTS; attempt++) {
      var code = codes.next();
      if (!stays.existsByStayCode(code)) {
        return code;
      }
    }
    throw new StayCodeUnavailableException(MAX_CODE_ATTEMPTS);
  }
}
