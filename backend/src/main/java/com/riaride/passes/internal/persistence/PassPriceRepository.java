package com.riaride.passes.internal.persistence;

import com.riaride.passes.internal.domain.PassPrice;
import com.riaride.passes.internal.domain.PassType;
import org.springframework.data.jpa.repository.JpaRepository;

/** Stores the base pass prices, one per pass type (BR3). */
public interface PassPriceRepository extends JpaRepository<PassPrice, PassType> {}
