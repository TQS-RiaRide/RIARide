package com.riaride.passes.internal.persistence;

import com.riaride.passes.internal.domain.UsageRule;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Stores the rules of use, each in force from its effective time. */
public interface UsageRuleRepository extends JpaRepository<UsageRule, UUID> {

  /**
   * Finds the rule in force at a moment: the latest one that applies from then or earlier.
   *
   * <p>Flyway seeds one from 1970, so there is always one.
   */
  Optional<UsageRule> findFirstByEffectiveFromLessThanEqualOrderByEffectiveFromDesc(Instant at);
}
