package com.riaride.accounts.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** A guest's stay at a hotel of the group, registered at check-in. */
@Entity
@Table(name = "stay")
public class Stay implements Persistable<UUID> {

  @Id private UUID id;

  @Column(name = "hotel_id", nullable = false, updatable = false)
  private UUID hotelId;

  @Column(name = "guest_name", nullable = false)
  private String guestName;

  @Column(name = "stay_code", nullable = false, updatable = false, length = StayCode.LENGTH)
  private StayCode stayCode;

  @Column(name = "check_in", nullable = false)
  private LocalDate checkIn;

  @Column(name = "check_out", nullable = false)
  private LocalDate checkOut;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private StayStatus status;

  // Only an early check-out may leave a stay without a night (RIA-1147).
  @Column(name = "checked_out_early", nullable = false)
  private boolean checkedOutEarly;

  // The id is assigned in the domain, so JPA cannot tell a new stay from an existing one.
  @Transient private boolean isNew;

  /** Creates an empty stay for JPA. */
  protected Stay() {
    // for JPA
  }

  private Stay(
      UUID hotelId, String guestName, StayCode stayCode, LocalDate checkIn, LocalDate checkOut) {
    this.id = UUID.randomUUID();
    this.hotelId = hotelId;
    this.guestName = guestName;
    this.stayCode = stayCode;
    this.checkIn = checkIn;
    this.checkOut = checkOut;
    this.status = StayStatus.ACTIVE;
    this.isNew = true;
  }

  /**
   * Registers a new active stay, not yet stored.
   *
   * <p>A stay may be registered late, after check-in, but not once it has ended; on the check-out
   * day it is still active.
   *
   * @param today the current date at the hotel
   * @throws InvalidStayDatesException when check-out is not after check-in
   * @throws StayAlreadyEndedException when today is after the check-out date
   */
  public static Stay register(
      UUID hotelId,
      String guestName,
      StayCode stayCode,
      LocalDate checkIn,
      LocalDate checkOut,
      LocalDate today) {
    if (!checkOut.isAfter(checkIn)) {
      throw new InvalidStayDatesException();
    }
    if (today.isAfter(checkOut)) {
      throw new StayAlreadyEndedException();
    }
    return new Stay(hotelId, guestName, stayCode, checkIn, checkOut);
  }

  /**
   * Tells whether the stay has ended, so its code can no longer be used to sign up (BR1).
   *
   * <p>The code can be used until the end of the check-out day, unless the hotel has already
   * checked the guest out or cancelled the stay.
   *
   * @param today the current date at the hotel
   */
  public boolean hasEndedOn(LocalDate today) {
    return status != StayStatus.ACTIVE || today.isAfter(checkOut);
  }

  /**
   * Checks the guest out early (RIA-1147): today becomes the check-out day.
   *
   * <p>The stay stays active until the end of today, as on any check-out day (BR9).
   *
   * @param today the current date at the hotel
   * @return {@code true} when the check-out changed, {@code false} when it already was today
   * @throws StayNotInProgressException when the stay has not started, has ended or was cancelled
   */
  public boolean checkOutOn(LocalDate today) {
    if (hasEndedOn(today) || today.isBefore(checkIn)) {
      throw new StayNotInProgressException();
    }
    if (!checkOut.isAfter(today)) {
      return false;
    }
    this.checkOut = today;
    this.checkedOutEarly = true;
    return true;
  }

  /**
   * Cancels a stay before its check-in day (RIA-1147): its code no longer works.
   *
   * @param today the current date at the hotel
   * @return {@code true} when this call cancelled the stay, {@code false} when it already was
   * @throws StayAlreadyStartedException when today is the check-in day or later
   */
  public boolean cancelOn(LocalDate today) {
    if (status == StayStatus.CANCELLED) {
      return false;
    }
    if (status != StayStatus.ACTIVE || !today.isBefore(checkIn)) {
      throw new StayAlreadyStartedException();
    }
    this.status = StayStatus.CANCELLED;
    return true;
  }

  /**
   * Tells whether the check-in day has come: before it, the stay is not active (BR1).
   *
   * @param today the current date at the hotel
   */
  public boolean hasStartedOn(LocalDate today) {
    return !today.isBefore(checkIn);
  }

  @Override
  public UUID getId() {
    return id;
  }

  @Override
  public boolean isNew() {
    return isNew;
  }

  @PostLoad
  @PostPersist
  void markNotNew() {
    this.isNew = false;
  }

  public UUID getHotelId() {
    return hotelId;
  }

  public String getGuestName() {
    return guestName;
  }

  public StayCode getStayCode() {
    return stayCode;
  }

  public LocalDate getCheckIn() {
    return checkIn;
  }

  public LocalDate getCheckOut() {
    return checkOut;
  }

  public StayStatus getStatus() {
    return status;
  }
}
