package com.riaride.passes.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * The pass type and amounts quoted the first time a purchase key was used (review of #128).
 *
 * <p>It is stored with the reservation and outlives it: a payment whose outcome is unknown releases
 * the pending pass, and its retry must send the provider the same amount with the same key, or the
 * provider refuses it and the guest pays again with a new key. Its id is the id of the pass the key
 * gives ({@link Pass#idFor}).
 */
@Entity
@Table(name = "pass_purchase_quote")
public class PassQuote implements Persistable<UUID> {

  @Id private UUID id;

  @Enumerated(EnumType.STRING)
  @Column(name = "pass_type", nullable = false, updatable = false)
  private PassType passType;

  @Column(name = "price_cents", nullable = false, updatable = false)
  private int priceCents;

  @Column(name = "deposit_cents", nullable = false, updatable = false)
  private int depositCents;

  @Column(name = "quoted_at", nullable = false, updatable = false)
  private Instant quotedAt;

  @Transient private boolean isNew;

  /** Creates an empty quote for JPA. */
  protected PassQuote() {
    // for JPA
  }

  private PassQuote(Pass pass, Instant quotedAt) {
    this.id = pass.getId();
    this.passType = pass.getPassType();
    this.priceCents = pass.getPriceCents();
    this.depositCents = pass.getDepositCents();
    this.quotedAt = quotedAt;
    this.isNew = true;
  }

  /**
   * Quotes the pass type, price and deposit of a pass reserved for a new purchase key.
   *
   * @param pass the reserved pass, whose id the quote takes
   * @param quotedAt when the quote was made
   * @throws IllegalArgumentException if the pass or the time is {@code null}
   */
  public static PassQuote of(Pass pass, Instant quotedAt) {
    if (pass == null || quotedAt == null) {
      throw new IllegalArgumentException("A quote needs a pass and the time it was quoted");
    }
    return new PassQuote(pass, quotedAt);
  }

  /** Returns the quoted amounts as a price, to build the same pass again on a retry. */
  public PassPrice price() {
    return new PassPrice(passType, priceCents, depositCents);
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

  public PassType getPassType() {
    return passType;
  }

  public int getPriceCents() {
    return priceCents;
  }

  public int getDepositCents() {
    return depositCents;
  }

  public Instant getQuotedAt() {
    return quotedAt;
  }
}
