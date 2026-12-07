package com.riaride.passes.internal.web;

import com.riaride.passes.internal.application.PassPriceService;
import com.riaride.passes.internal.domain.PassType;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// The base pass prices (RIA-121), one per pass type for every hotel of the group (BR3). Anyone
// reads them, as the landing page shows them before login; hotel managers and admins change them.
// SecurityConfiguration applies the same roles.
@RestController
@RequestMapping("/api/v1/pass-prices")
class PassPriceController {

  private final PassPriceService prices;

  PassPriceController(PassPriceService prices) {
    this.prices = prices;
  }

  @GetMapping
  List<PassPriceResponse> prices() {
    return prices.prices().stream().map(PassPriceResponse::from).toList();
  }

  // New purchases use the new price; a pass already bought keeps the one it was sold at.
  @PutMapping("/{passType}")
  @PreAuthorize("hasAnyRole('HOTEL_MANAGER', 'ADMIN')")
  PassPriceResponse change(
      @PathVariable PassType passType, @Valid @RequestBody PassPriceRequest request) {
    return PassPriceResponse.from(prices.changePrice(passType, request.priceCents()));
  }
}
