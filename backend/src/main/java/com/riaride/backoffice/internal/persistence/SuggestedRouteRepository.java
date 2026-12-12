package com.riaride.backoffice.internal.persistence;

import com.riaride.backoffice.internal.domain.SuggestedRoute;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/** Stores the suggested routes with their ordered stops. */
public interface SuggestedRouteRepository extends JpaRepository<SuggestedRoute, UUID> {

  // The stops are read with the routes in one query, not one query per route (review of #129).
  @Override
  @EntityGraph(attributePaths = "hubIds")
  List<SuggestedRoute> findAll();
}
