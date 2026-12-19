package com.riaride.payments;

/**
 * A positive amount in euro cents. The platform charges only in euros.
 *
 * @param cents the amount in euro cents, greater than zero
 */
public record Money(long cents) {

  public static final String CURRENCY = "eur";

  /**
   * Checks the amount.
   *
   * @throws IllegalArgumentException if cents is zero or negative
   */
  public Money {
    if (cents <= 0) {
      throw new IllegalArgumentException("A payment amount must be positive");
    }
  }

  /**
   * Returns an amount of euro cents.
   *
   * @param cents the amount in euro cents
   * @return the amount
   * @throws IllegalArgumentException if cents is zero or negative
   */
  public static Money cents(long cents) {
    return new Money(cents);
  }

  /**
   * Returns an amount of euros and cents.
   *
   * @param euros the whole euros
   * @param cents the part below one euro, from 0 to 99
   * @return the amount
   * @throws IllegalArgumentException if cents is out of range, the total is zero or negative, or it
   *     does not fit in a {@code long} of cents
   */
  public static Money euros(long euros, int cents) {
    if (cents < 0 || cents > 99) {
      throw new IllegalArgumentException("Cents must be from 0 to 99");
    }
    try {
      return new Money(Math.addExact(Math.multiplyExact(euros, 100L), cents));
    } catch (ArithmeticException overflow) {
      throw new IllegalArgumentException("Amount is too large", overflow);
    }
  }

  /** Returns the currency code, always {@value #CURRENCY}. */
  public String currencyCode() {
    return CURRENCY;
  }
}
