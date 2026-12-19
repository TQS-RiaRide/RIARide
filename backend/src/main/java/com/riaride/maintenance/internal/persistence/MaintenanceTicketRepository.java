package com.riaride.maintenance.internal.persistence;

import com.riaride.maintenance.RepairedTicket;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.domain.TicketStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Stores maintenance tickets. */
public interface MaintenanceTicketRepository extends JpaRepository<MaintenanceTicket, UUID> {

  /**
   * Finds the ticket and locks its row until the transaction ends (SELECT ... FOR UPDATE).
   *
   * <p>Two assignments of the same ticket are thus applied one after the other and the last one
   * wins (RIA-93).
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t from MaintenanceTicket t where t.id = :id")
  Optional<MaintenanceTicket> findByIdForUpdate(@Param("id") UUID id);

  /**
   * Returns a technician's open tickets, earliest deadline first and then by id, so equal deadlines
   * keep the same order on every call (RIA-93).
   *
   * <p>OPEN is a literal, so PostgreSQL can use V18's partial index (where status = 'OPEN') even
   * with a generic plan.
   */
  @Query(
      """
      select t from MaintenanceTicket t
      where t.technicianId = :technicianId
        and t.status = com.riaride.maintenance.internal.domain.TicketStatus.OPEN
      order by t.slaDueAt asc, t.id asc
      """)
  List<MaintenanceTicket> findOpenByTechnicianId(@Param("technicianId") String technicianId);

  /**
   * Returns the bike a ticket is for, without loading or locking the ticket (RIA-94): the bike's
   * row is locked before the ticket's.
   */
  @Query("select t.vehicleId from MaintenanceTicket t where t.id = :id")
  Optional<UUID> findVehicleIdById(@Param("id") UUID id);

  /**
   * Tells whether another ticket of the bike has this status (RIA-94): a bike returns to service
   * only when the ticket being closed was its last open one.
   */
  boolean existsByVehicleIdAndStatusAndIdNot(UUID vehicleId, TicketStatus status, UUID id);

  /**
   * Returns the ids of the open tickets not yet marked out of SLA whose deadline has been reached,
   * the exact deadline included (RIA-95), for {@code SlaBreachJob}.
   */
  // OPEN is a literal, so PostgreSQL can use V29's partial index (ix_maintenance_ticket_sla_watch).
  @Query(
      """
      select t.id from MaintenanceTicket t
      where t.status = com.riaride.maintenance.internal.domain.TicketStatus.OPEN
        and t.outOfSlaAt is null
        and t.slaDueAt <= :now
      order by t.slaDueAt asc, t.id asc
      """)
  List<UUID> findIdsOfOpenUnmarkedDueBy(@Param("now") Instant now);

  /**
   * Returns every open ticket, earliest deadline first and then by id, for the tickets page's list
   * (RIA-95) and the fleet dashboard (RIA-120).
   */
  @Query(
      """
      select t from MaintenanceTicket t
      where t.status = com.riaride.maintenance.internal.domain.TicketStatus.OPEN
      order by t.slaDueAt asc, t.id asc
      """)
  List<MaintenanceTicket> findOpen();

  /** Returns every closed ticket, the last one closed first and then by id (RIA-1145). */
  @Query(
      """
      select t from MaintenanceTicket t
      where t.status = com.riaride.maintenance.internal.domain.TicketStatus.CLOSED
      order by t.resolvedAt desc, t.id asc
      """)
  List<MaintenanceTicket> findClosed();

  /** Returns a technician's closed tickets, in the order of {@link #findClosed} (RIA-1145). */
  @Query(
      """
      select t from MaintenanceTicket t
      where t.technicianId = :technicianId
        and t.status = com.riaride.maintenance.internal.domain.TicketStatus.CLOSED
      order by t.resolvedAt desc, t.id asc
      """)
  List<MaintenanceTicket> findClosedByTechnicianId(@Param("technicianId") String technicianId);

  /**
   * Returns whether a ticket was already opened for this fault message (RIA-97): a fault is
   * delivered at least once, so a redelivery must not open a second ticket.
   */
  boolean existsByFaultMessageId(UUID faultMessageId);

  /** Returns whether a ticket linked to this pass has this status (RIA-114). */
  boolean existsByPassIdAndStatus(UUID passId, TicketStatus status);

  /**
   * Returns whether the bike has a ticket with this status for this fault code (RIA-97): while one
   * is open, the same fault reported again opens no other ticket.
   */
  boolean existsByVehicleIdAndFaultCodeAndStatus(
      UUID vehicleId, String faultCode, TicketStatus status);

  /**
   * Returns the tickets closed in [from, to), for availability against the SLA and time to repair
   * (RIA-122).
   */
  @Query(
      """
      select new com.riaride.maintenance.RepairedTicket(
          t.vehicleId, t.openedAt, t.resolvedAt, t.slaDueAt)
      from MaintenanceTicket t
      where t.resolvedAt >= :from and t.resolvedAt < :to
      """)
  List<RepairedTicket> repairedBetween(@Param("from") Instant from, @Param("to") Instant to);
}
