package com.riaride.maintenance.internal.persistence;

import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.domain.TicketStatus;
import jakarta.persistence.LockModeType;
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

  // A technician's tickets with this status, earliest deadline first and then by id, so equal
  // deadlines keep the same order on every call (RIA-93). For OPEN, V18's partial index serves it.
  List<MaintenanceTicket> findByTechnicianIdAndStatusOrderBySlaDueAtAscIdAsc(
      String technicianId, TicketStatus status);
}
