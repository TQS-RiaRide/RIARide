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

public interface MaintenanceTicketRepository extends JpaRepository<MaintenanceTicket, UUID> {

  // Locks the ticket row until the transaction ends (SELECT ... FOR UPDATE), so two assignments of
  // the same ticket are applied one after the other and the last one wins (RIA-93).
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t from MaintenanceTicket t where t.id = :id")
  Optional<MaintenanceTicket> findByIdForUpdate(@Param("id") UUID id);

  // A technician's open tickets, earliest deadline first and then by id, so equal deadlines keep
  // the same order on every call (RIA-93). OPEN is a literal, so PostgreSQL can use V18's partial
  // index (where status = 'OPEN') even with a generic plan.
  @Query(
      """
      select t from MaintenanceTicket t
      where t.technicianId = :technicianId
        and t.status = com.riaride.maintenance.internal.domain.TicketStatus.OPEN
      order by t.slaDueAt asc, t.id asc
      """)
  List<MaintenanceTicket> findOpenByTechnicianId(@Param("technicianId") String technicianId);

  /**
   * Lists every open ticket, assigned or not, in the same order (RIA-1090).
   *
   * <p>The operator assigns from it and the fleet dashboard lists it by SLA deadline. Uses V18's
   * partial index too.
   */
  @Query(
      """
      select t from MaintenanceTicket t
      where t.status = com.riaride.maintenance.internal.domain.TicketStatus.OPEN
      order by t.slaDueAt asc, t.id asc
      """)
  List<MaintenanceTicket> findAllOpen();

  // The bike a ticket is for, read without loading or locking the ticket (RIA-94): the bike's row
  // is locked before the ticket's.
  @Query("select t.vehicleId from MaintenanceTicket t where t.id = :id")
  Optional<UUID> findVehicleIdById(@Param("id") UUID id);

  // Whether another ticket of the bike has this status (RIA-94): a bike returns to service only
  // when the ticket being closed was its last open one.
  boolean existsByVehicleIdAndStatusAndIdNot(UUID vehicleId, TicketStatus status, UUID id);

  // Whether a ticket was already opened for this fault message (RIA-97): a fault is delivered at
  // least once, so a redelivery must not open a second ticket.
  boolean existsByFaultMessageId(UUID faultMessageId);

  // Whether the bike has a ticket with this status for this fault code (RIA-97): while one is open,
  // the same fault reported again opens no other ticket.
  boolean existsByVehicleIdAndFaultCodeAndStatus(
      UUID vehicleId, String faultCode, TicketStatus status);

  // The tickets closed in [from, to), for availability against the SLA and time to repair
  // (RIA-122).
  @Query(
      """
      select new com.riaride.maintenance.RepairedTicket(
          t.vehicleId, t.openedAt, t.resolvedAt, t.slaDueAt)
      from MaintenanceTicket t
      where t.resolvedAt >= :from and t.resolvedAt < :to
      """)
  List<RepairedTicket> repairedBetween(@Param("from") Instant from, @Param("to") Instant to);
}
