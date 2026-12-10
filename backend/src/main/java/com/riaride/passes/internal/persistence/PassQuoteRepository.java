package com.riaride.passes.internal.persistence;

import com.riaride.passes.internal.domain.PassQuote;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Stores the purchase quotes, each under the id of the pass its purchase key gives. */
public interface PassQuoteRepository extends JpaRepository<PassQuote, UUID> {}
