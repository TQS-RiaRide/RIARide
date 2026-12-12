package com.riaride.passes.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * The base price and deposit of a pass type, for every hotel of the group (BR3, ADR 0013).
 *
 * <p>A hotel manager changes the price (RIA-121); passes already bought keep theirs, since they
 * copy it.
 */
@Entity
@Table(name = "pass_price")
public class PassPrice {

  // 500.00 EUR: well above any pass, so a price typed in euros where cents were meant is refused.
  public static final int MAX_PRICE_CENTS = 50_000;

  @Id
  @Enumerated(EnumType.STRING)
  @Column(name = "pass_type")
  private PassType passType;

  @Column(name = "price_cents", nullable = false)
  private int priceCents;

  @Column(name = "deposit_cents", nullable = false)
  private int depositCents;

  /** Creates an empty price for JPA. */
  protected PassPrice() {
    // for JPA
  }

  /**
   * Creates the base price of a pass type.
   *
   * @param priceCents the price, in cents
   * @param depositCents the deposit (BR5), in cents
   * @throws IllegalArgumentException if the price or the deposit is not positive
   */
  public PassPrice(PassType passType, int priceCents, int depositCents) {
    this.passType = passType;
    apply(priceCents, depositCents);
  }

  /**
   * Changes the price and the deposit, both in cents.
   *
   * @throws IllegalArgumentException if the price or the deposit is not positive
   */
  public void change(int priceCents, int depositCents) {
    apply(priceCents, depositCents);
  }

  /**
   * Changes the price only; the deposit (BR5) is not changed with it (RIA-121).
   *
   * @param priceCents the new price in cents, from 1 to {@link #MAX_PRICE_CENTS}
   * @throws InvalidPassPriceException if the price is out of that range
   */
  public void changePrice(int priceCents) {
    if (priceCents <= 0 || priceCents > MAX_PRICE_CENTS) {
      throw new InvalidPassPriceException(
          "priceCents", "The price must be from 0.01 EUR to 500.00 EUR.");
    }
    this.priceCents = priceCents;
  }

  // Private so the constructor never calls a method a JPA proxy could override.
  private void apply(int priceCents, int depositCents) {
    if (priceCents <= 0 || depositCents <= 0) {
      throw new IllegalArgumentException("A pass price and deposit must be positive");
    }
    this.priceCents = priceCents;
    this.depositCents = depositCents;
  }

  public PassType getPassType() {
    return passType;
  }

  public int getPriceCents() {
    return priceCents;
  }

  public int getDepositCents() {
    return depositCents;
  }
}
