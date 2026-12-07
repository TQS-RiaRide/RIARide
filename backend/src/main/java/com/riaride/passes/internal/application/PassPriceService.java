package com.riaride.passes.internal.application;

import com.riaride.passes.internal.domain.PassPrice;
import com.riaride.passes.internal.domain.PassType;
import com.riaride.passes.internal.persistence.PassPriceRepository;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Reads and changes the base pass prices (RIA-121): one per pass type for every hotel of the group
// (BR3). A change applies to the purchases made after it; a pass already bought keeps its price.
@Service
public class PassPriceService {

  private final PassPriceRepository prices;

  public PassPriceService(PassPriceRepository prices) {
    this.prices = prices;
  }

  @Transactional(readOnly = true)
  public List<PassPrice> prices() {
    return prices.findAll().stream().sorted(Comparator.comparing(PassPrice::getPassType)).toList();
  }

  @Transactional
  public PassPrice changePrice(PassType passType, int priceCents) {
    var price = prices.findById(passType).orElseThrow(PassPriceNotSetException::new);
    price.changePrice(priceCents);
    return prices.save(price);
  }
}
