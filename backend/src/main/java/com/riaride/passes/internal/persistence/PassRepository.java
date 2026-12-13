package com.riaride.passes.internal.persistence;

import com.riaride.passes.internal.domain.Pass;
import com.riaride.passes.internal.domain.PassStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Stores the guests' passes. */
public interface PassRepository extends JpaRepository<Pass, UUID> {

  /** Tells whether the guest holds a pass in any of the given statuses. */
  boolean existsByGuestIdAndStatusIn(UUID guestId, Collection<PassStatus> statuses);

  /** Tells whether the guest holds, or ever held, a pass. */
  boolean existsByGuestId(UUID guestId);

  /** Tells whether the pass exists and belongs to the guest. */
  boolean existsByIdAndGuestId(UUID id, UUID guestId);

  /**
   * Deletes the pass only while it is in the given status.
   *
   * @return the number of passes deleted, zero or one
   */
  long deleteByIdAndStatus(UUID id, PassStatus status);

  /** Finds a pass of the guest in any of the given statuses. */
  Optional<Pass> findFirstByGuestIdAndStatusIn(UUID guestId, Collection<PassStatus> statuses);

  /** Returns the guest's latest passes, closed ones included, newest first (bug RIA-1140). */
  List<Pass> findTop100ByGuestIdOrderByCreatedAtDesc(UUID guestId);

  /**
   * Returns the ids of the passes that have ended by the given time (RIA-89).
   *
   * <p>These are active passes past their expiry, and paid passes never used whose stay has ended.
   * Ids only: EndedPassClosingJob then closes each pass in a transaction of its own.
   */
  @Query(
      """
      select p.id from Pass p
      where p.status = com.riaride.passes.internal.domain.PassStatus.ACTIVE and p.expiresAt <= :at
         or p.status = com.riaride.passes.internal.domain.PassStatus.INACTIVE
            and p.stayEndsAt <= :at
      """)
  List<UUID> findIdsOfEndedPasses(@Param("at") Instant at);

  /** Returns the ids of the closed passes whose deposit is still held (RIA-114). */
  @Query(
      """
      select p.id from Pass p
      where p.status = com.riaride.passes.internal.domain.PassStatus.CLOSED
        and p.depositStatus = com.riaride.passes.internal.domain.DepositStatus.HELD
      """)
  List<UUID> findIdsOfClosedPassesWithHeldDeposit();

  /** Finds a pass of the guest in any of the statuses and locks its row for writing. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select p from Pass p where p.guestId = :guestId and p.status in :statuses")
  Optional<Pass> findByGuestIdAndStatusInForUpdate(
      @Param("guestId") UUID guestId, @Param("statuses") Collection<PassStatus> statuses);

  /**
   * Returns the ids of the purchases left pending for longer than the given time (RIA-174).
   *
   * <p>A purchase reserves its pass as PENDING before the charge, and the reservation is stored
   * with the database's time (created_at), so the age is measured with that time too. Ids only:
   * StalePurchaseReconciliationJob then settles each pass in a transaction of its own.
   *
   * @param seconds how long a purchase may stay pending before it is settled
   */
  @Query(
      value =
          """
          select id from pass
          where status = 'PENDING' and created_at <= now() - make_interval(secs => :seconds)
          order by created_at
          """,
      nativeQuery = true)
  List<UUID> findIdsOfPurchasesPendingLongerThan(@Param("seconds") long seconds);

  /** Finds the pass and locks its row for writing until the transaction ends. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select p from Pass p where p.id = :id")
  Optional<Pass> findByIdForUpdate(@Param("id") UUID id);
}
