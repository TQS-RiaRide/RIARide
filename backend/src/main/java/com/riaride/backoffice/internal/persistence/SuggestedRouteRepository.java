package com.riaride.backoffice.internal.persistence;

import com.riaride.backoffice.internal.domain.SuggestedRoute;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SuggestedRouteRepository extends JpaRepository<SuggestedRoute, UUID> {}
