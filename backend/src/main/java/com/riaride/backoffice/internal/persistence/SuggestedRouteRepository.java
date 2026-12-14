package com.riaride.backoffice.internal.persistence;

import com.riaride.backoffice.internal.domain.SuggestedRoute;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Stores the suggested routes with their ordered stops. */
public interface SuggestedRouteRepository extends JpaRepository<SuggestedRoute, UUID> {

  // The stops are read with the routes in one query, not one query per route (review of #129).
  @Override
  @EntityGraph(attributePaths = "hubIds")
  List<SuggestedRoute> findAll();

  /** Finds the route and locks its row, so it is changed or deleted by one request at a time. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select r from SuggestedRoute r where r.id = :id")
  Optional<SuggestedRoute> findByIdForUpdate(@Param("id") UUID id);

  /** Tells whether a route that is not deleted has the hub as a stop. */
  @Query("select count(r) > 0 from SuggestedRoute r join r.hubIds h where h = :hubId")
  boolean goesThrough(@Param("hubId") UUID hubId);
}
