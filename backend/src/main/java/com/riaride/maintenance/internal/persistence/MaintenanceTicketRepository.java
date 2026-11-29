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

  // A technician's open tickets, earliest deadline first and then by id, so equal deadlines keep
  // the same order on every call (RIA-93). OPEN is written as a literal, so PostgreSQL can match
  // V18's partial index (where status = 'OPEN') even with a generic plan, which a bound status
  // alone would not let it prove. Only open tickets are ever listed: for any other status the
  // answer is empty. The name and the status parameter are kept for the callers and tests.
  @Query(
      """
      select t from MaintenanceTicket t
      where t.technicianId = :technicianId
        and t.status = com.riaride.maintenance.internal.domain.TicketStatus.OPEN
        and t.status = :status
      order by t.slaDueAt asc, t.id asc
      """)
  List<MaintenanceTicket> findByTechnicianIdAndStatusOrderBySlaDueAtAscIdAsc(
      @Param("technicianId") String technicianId, @Param("status") TicketStatus status);
}
