package com.riaride.passes.internal.domain;

import com.riaride.payments.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.springframework.data.domain.Persistable;

/**
 * A guest's pass.
 *
 * <p>It copies the price and deposit at purchase, so later price changes do not alter it
 * (architecture, section 7). It is reserved as PENDING before the card is charged, becomes INACTIVE
 * once paid, and stays inactive until the first trip (BR4). It also keeps the end of the guest's
 * stay, which no pass outlasts (RIA-87).
 */
@Entity
@Table(name = "pass")
// Only changed columns are written, so confirming a payment never puts back an end of the stay that
// an early check-out changed meanwhile (RIA-1147).
@DynamicUpdate
public class Pass implements Persistable<UUID> {

  @Id private UUID id;

  @Column(name = "guest_id", nullable = false, updatable = false)
  private UUID guestId;

  @Enumerated(EnumType.STRING)
  @Column(name = "pass_type", nullable = false, updatable = false)
  private PassType passType;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private PassStatus status;

  @Column(name = "price_cents", nullable = false, updatable = false)
  private int priceCents;

  @Column(name = "deposit_cents", nullable = false, updatable = false)
  private int depositCents;

  @Enumerated(EnumType.STRING)
  @Column(name = "deposit_status", nullable = false)
  private DepositStatus depositStatus;

  // The amount given back once the deposit is settled (RIA-114); null while it is held.
  @Column(name = "deposit_refunded_cents")
  private Integer depositRefundedCents;

  // When the deposit refund was first asked of the provider (RIA-114). Retries use the same key,
  // which the provider honours for a limited time only, so they stop a while after this.
  @Column(name = "deposit_refund_requested_at")
  private Instant depositRefundRequestedAt;

  // Set when a technician attributes damage to the guest (RIA-114): the deposit is then withheld.
  @Column(name = "damage_attributed", nullable = false)
  private boolean damageAttributed;

  @Column(name = "activated_at")
  private Instant activatedAt;

  @Column(name = "expires_at")
  private Instant expiresAt;

  @Column(name = "stay_ends_at", nullable = false)
  private Instant stayEndsAt;

  // Set by the database when the purchase reserves the pass; only read, to order the history.
  @Column(name = "created_at", insertable = false, updatable = false)
  private Instant createdAt;

  // The id is assigned in the domain, so JPA cannot tell a new pass from an existing one.
  @Transient private boolean isNew;

  /** Creates an empty pass for JPA. */
  protected Pass() {
    // for JPA
  }

  private Pass(UUID guestId, PassPrice price, String purchaseKey, Instant stayEndsAt) {
    // Derived from the guest-scoped idempotency key: a retry builds the same pass, so the
    // payment provider receives the same reference and returns its cached result.
    this.id = idFor(purchaseKey);
    this.guestId = guestId;
    this.passType = price.getPassType();
    this.status = PassStatus.PENDING;
    this.priceCents = price.getPriceCents();
    this.depositCents = price.getDepositCents();
    this.depositStatus = DepositStatus.HELD;
    this.stayEndsAt = stayEndsAt;
    this.isNew = true;
  }

  /**
   * Creates a pass reserved as PENDING, with a held deposit.
   *
   * <p>Its id is derived from the purchase key (see {@link #idFor}), so a retry builds the same
   * pass and the payment provider receives the same reference.
   *
   * @param guestId the buying guest
   * @param price the base price whose price and deposit the pass copies
   * @param purchaseKey the guest-scoped idempotency key of the purchase
   * @param stayEndsAt the end of the guest's stay, which the pass never outlasts
   * @throws IllegalArgumentException if any argument is {@code null} or the key is blank
   */
  public static Pass purchase(
      UUID guestId, PassPrice price, String purchaseKey, Instant stayEndsAt) {
    if (guestId == null
        || price == null
        || purchaseKey == null
        || purchaseKey.isBlank()
        || stayEndsAt == null) {
      throw new IllegalArgumentException(
          "A pass needs a guest, a base price, a purchase key and the end of the stay");
    }
    return new Pass(guestId, price, purchaseKey, stayEndsAt);
  }

  /**
   * Returns the reference a purchase sends to the payment provider for this pass, an opaque id with
   * no personal data, by which the payment is found again (RIA-174).
   */
  public static String providerReference(UUID passId) {
    return "pass-" + passId;
  }

  /** Returns the id of the pass a guest-scoped purchase key gives, a name-based UUID. */
  public static UUID idFor(String purchaseKey) {
    return UUID.nameUUIDFromBytes(purchaseKey.getBytes(StandardCharsets.UTF_8));
  }

  /**
   * Records that the payment went through: the pass becomes INACTIVE until the first trip (BR4).
   *
   * @throws IllegalStateException if the pass is not PENDING
   */
  public void confirmPayment() {
    if (status != PassStatus.PENDING) {
      throw new IllegalStateException("Only a pending pass can be confirmed");
    }
    this.status = PassStatus.INACTIVE;
  }

  /**
   * Activates the pass at its first trip (BR4); later trips keep the first activation and expiry
   * times.
   *
   * <p>BR2: the pass then lasts for its type's duration, but never past the end of the stay
   * (Product Owner decision, RIA-87), so a stay pass ends exactly then.
   *
   * @throws IllegalStateException if the pass is neither paid (INACTIVE) nor already ACTIVE
   */
  public void activate(Instant at) {
    if (status == PassStatus.ACTIVE) {
      return;
    }
    if (status != PassStatus.INACTIVE) {
      throw new IllegalStateException("Only a paid pass can be activated");
    }
    this.status = PassStatus.ACTIVE;
    this.activatedAt = at;
    this.expiresAt =
        passType
            .duration()
            .map(at::plus)
            .filter(end -> end.isBefore(stayEndsAt))
            .orElse(stayEndsAt);
  }

  /**
   * Brings the end of the guest's stay forward, after an early check-out (RIA-1147).
   *
   * <p>BR2 and BR9: an active pass then expires no later than that end. A stay is never extended.
   *
   * @param end the new end of the stay
   */
  public void endStayNoLaterThan(Instant end) {
    if (!end.isBefore(stayEndsAt)) {
      return;
    }
    this.stayEndsAt = end;
    if (expiresAt != null && expiresAt.isAfter(end)) {
      this.expiresAt = end;
    }
  }

  /**
   * Tells whether the pass can be used for a trip at the given time.
   *
   * <p>A pass can be used once paid and until it ends: an unused pass until the end of the stay
   * (BR1), an active one until it expires. Neither can be used at that end instant itself.
   */
  public boolean isUsableAt(Instant now) {
    return status == PassStatus.INACTIVE && stayEndsAt.isAfter(now)
        || status == PassStatus.ACTIVE && expiresAt.isAfter(now);
  }

  /**
   * Closes the pass if it has ended by the given time (BR8, BR9, RIA-89).
   *
   * <p>A pass that ends during a trip stays active until that trip ends, so the trip goes on and
   * its time after the end is charged as overtime. The trip's end then closes it, if it came at or
   * after the end of the pass. The deposit stays held until its refund (RIA-114). A pass that ends
   * with no trip in progress is closed the same way (EndedPassClosingJob), and so is a paid pass
   * that was never used, once the stay has ended (BR1).
   *
   * @return {@code true} only when this call closed the pass
   */
  public boolean closeIfEndedAt(Instant at) {
    var ended =
        status == PassStatus.ACTIVE && !expiresAt.isAfter(at)
            || status == PassStatus.INACTIVE && !stayEndsAt.isAfter(at);
    if (!ended) {
      return false;
    }
    this.status = PassStatus.CLOSED;
    return true;
  }

  /**
   * Tells whether the deposit is due for settlement (RIA-114).
   *
   * <p>The deposit is settled once the pass is closed, and once only.
   */
  public boolean awaitsDepositSettlement() {
    return status == PassStatus.CLOSED && depositStatus == DepositStatus.HELD;
  }

  /**
   * Returns the part of the deposit to refund once unpaid overtime is taken from it (BR5).
   *
   * <p>Product Owner, 3 December: overtime left unpaid is taken from the deposit; the rest is
   * refunded, nothing when the overtime takes all of it. Damage a technician attributed to the
   * guest withholds the whole deposit (RIA-114).
   *
   * @param unpaidOvertimeCents the overtime left unpaid, in cents
   * @return the refund in cents, from zero to the deposit
   * @throws IllegalArgumentException if the unpaid overtime is negative
   */
  public long depositRefundAfter(long unpaidOvertimeCents) {
    if (unpaidOvertimeCents < 0) {
      throw new IllegalArgumentException("Unpaid overtime cannot be negative");
    }
    if (damageAttributed) {
      return 0;
    }
    return Math.max(0, depositCents - unpaidOvertimeCents);
  }

  /**
   * Records that a technician attributed damage to the guest, so the deposit is withheld (RIA-114).
   *
   * <p>It may be recorded before the pass is closed. If the deposit is no longer {@code HELD}
   * (already refunded, withheld or failed), it is refused so the caller does not report a
   * withholding that did not happen.
   *
   * @throws DepositAlreadySettledException if the deposit is no longer {@code HELD}
   */
  public void damageAttributed() {
    if (depositStatus != DepositStatus.HELD) {
      throw new DepositAlreadySettledException(
          "The deposit is already settled and cannot be withheld for damage.");
    }
    this.damageAttributed = true;
  }

  /** Tells whether damage was attributed to the guest (RIA-114). */
  public boolean isDamageAttributed() {
    return damageAttributed;
  }

  /**
   * Records that the deposit was refunded.
   *
   * @param refundedCents the amount refunded, in cents
   * @throws IllegalArgumentException if the amount is negative or more than the deposit
   * @throws IllegalStateException if the pass is not closed or its deposit is already settled
   */
  public void depositRefunded(long refundedCents) {
    if (refundedCents < 0 || refundedCents > depositCents) {
      throw new IllegalArgumentException("A refund is at most the deposit");
    }
    settleDeposit(DepositStatus.REFUNDED, (int) refundedCents);
  }

  /**
   * Records when the deposit refund was first asked of the provider (RIA-114).
   *
   * <p>The first request is kept: later retries do not move it.
   *
   * @throws IllegalStateException if the pass is not closed or its deposit is already settled
   */
  public void depositRefundRequested(Instant at) {
    if (!awaitsDepositSettlement()) {
      throw new IllegalStateException("A deposit is refunded only after the pass is closed");
    }
    if (depositRefundRequestedAt == null) {
      this.depositRefundRequestedAt = at;
    }
  }

  /**
   * Records that the deposit was withheld, with nothing refunded.
   *
   * @throws IllegalStateException if the pass is not closed or its deposit is already settled
   */
  public void depositWithheld() {
    settleDeposit(DepositStatus.WITHHELD, 0);
  }

  /**
   * Records that the provider refused the refund for good: someone has to follow it up by hand.
   *
   * @throws IllegalStateException if the pass is not closed or its deposit is already settled
   */
  public void depositRefundFailed() {
    settleDeposit(DepositStatus.REFUND_FAILED, 0);
  }

  private void settleDeposit(DepositStatus settled, int refundedCents) {
    if (!awaitsDepositSettlement()) {
      throw new IllegalStateException("The deposit is settled once, after the pass is closed");
    }
    this.depositStatus = settled;
    this.depositRefundedCents = refundedCents;
  }

  /** Returns the price and the deposit, charged together at purchase (BR3, BR5). */
  public Money amountToCharge() {
    return Money.cents((long) priceCents + depositCents);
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

  public UUID getGuestId() {
    return guestId;
  }

  public PassType getPassType() {
    return passType;
  }

  public PassStatus getStatus() {
    return status;
  }

  public int getPriceCents() {
    return priceCents;
  }

  public int getDepositCents() {
    return depositCents;
  }

  public DepositStatus getDepositStatus() {
    return depositStatus;
  }

  public Integer getDepositRefundedCents() {
    return depositRefundedCents;
  }

  public Instant getDepositRefundRequestedAt() {
    return depositRefundRequestedAt;
  }

  public Instant getActivatedAt() {
    return activatedAt;
  }

  public Instant getExpiresAt() {
    return expiresAt;
  }

  public Instant getStayEndsAt() {
    return stayEndsAt;
  }
}
