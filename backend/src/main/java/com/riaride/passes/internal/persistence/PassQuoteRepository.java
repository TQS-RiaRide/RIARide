package com.riaride.passes.internal.persistence;

import com.riaride.passes.internal.domain.PassQuote;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PassQuoteRepository extends JpaRepository<PassQuote, UUID> {}
