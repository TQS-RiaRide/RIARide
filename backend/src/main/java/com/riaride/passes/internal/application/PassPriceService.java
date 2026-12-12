package com.riaride.passes.internal.application;

import com.riaride.passes.internal.domain.PassPrice;
import com.riaride.passes.internal.domain.PassType;
import com.riaride.passes.internal.persistence.PassPriceRepository;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads and changes the base pass prices (RIA-121): one per pass type for every hotel of the group
 * (BR3).
 *
 * <p>A change applies to the purchases made after it; a pass already bought keeps its price.
 */
@Service
public class PassPriceService {

  private final PassPriceRepository prices;

  /** Creates the service with the price repository. */
  public PassPriceService(PassPriceRepository prices) {
    this.prices = prices;
  }

  /** Returns the base price and deposit of every pass type, in the order of {@link PassType}. */
  @Transactional(readOnly = true)
  public List<PassPrice> prices() {
    return prices.findAll().stream().sorted(Comparator.comparing(PassPrice::getPassType)).toList();
  }

  /**
   * Changes the base price of a pass type; its deposit stays the same.
   *
   * @param priceCents the new price in cents, from 1 to {@link PassPrice#MAX_PRICE_CENTS}
   * @return the stored price
   * @throws PassPriceNotSetException if the pass type has no price yet
   * @throws com.riaride.passes.internal.domain.InvalidPassPriceException if the price is out of
   *     range
   */
  @Transactional
  public PassPrice changePrice(PassType passType, int priceCents) {
    var price = prices.findById(passType).orElseThrow(PassPriceNotSetException::new);
    price.changePrice(priceCents);
    return prices.save(price);
  }
}
