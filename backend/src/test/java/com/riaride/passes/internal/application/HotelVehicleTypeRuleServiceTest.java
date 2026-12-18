package com.riaride.passes.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.HotelDirectory;
import com.riaride.accounts.HotelSummary;
import com.riaride.fleet.VehicleType;
import com.riaride.passes.internal.domain.HotelVehicleTypeRule;
import com.riaride.passes.internal.domain.InvalidUsageRuleException;
import com.riaride.passes.internal.persistence.HotelVehicleTypeRuleRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): per-hotel allowed vehicle type rule service (RIA-3823, BR14).
@ExtendWith(MockitoExtension.class)
class HotelVehicleTypeRuleServiceTest {

  private static final UUID CENTRO = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID PRAIA = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");

  @Mock private HotelVehicleTypeRuleRepository rules;
  @Mock private HotelDirectory hotels;

  private HotelVehicleTypeRuleService service;

  @BeforeEach
  void setUp() {
    service = new HotelVehicleTypeRuleService(rules, hotels, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Requirement("RIA-3823")
  @Test
  void shouldScopeListToManagedHotelForManagerAndShowAllForAdmin() {
    when(hotels.findAll())
        .thenReturn(
            List.of(
                new HotelSummary(CENTRO, "Marés Centro"), new HotelSummary(PRAIA, "Marés Praia")));
    when(rules.findAll())
        .thenReturn(List.of(HotelVehicleTypeRule.create(CENTRO, Set.of(VehicleType.E_BIKE), NOW)));

    var managerView = service.listFor(HotelRuleEditor.managerOf(CENTRO));
    assertThat(managerView).hasSize(1);
    assertThat(managerView.get(0).hotelId()).isEqualTo(CENTRO);
    assertThat(managerView.get(0).allowedTypes()).containsExactly(VehicleType.E_BIKE);

    var adminView = service.listFor(HotelRuleEditor.admin());
    assertThat(adminView).hasSize(2);
    assertThat(adminView.get(1).allowedTypes())
        .containsExactlyInAnyOrder(VehicleType.E_BIKE, VehicleType.E_SCOOTER);
  }

  @Requirement("RIA-3823")
  @Test
  void shouldRefuseEmptySetBeforeReadingHotels() {
    assertThatThrownBy(() -> service.change(CENTRO, Set.of(), HotelRuleEditor.admin()))
        .isInstanceOf(InvalidUsageRuleException.class);
  }

  @Requirement("RIA-3823")
  @Test
  void shouldRefuseUnknownHotel() {
    when(hotels.findAll()).thenReturn(List.of(new HotelSummary(CENTRO, "Marés Centro")));

    assertThatThrownBy(
            () -> service.change(PRAIA, Set.of(VehicleType.E_BIKE), HotelRuleEditor.admin()))
        .isInstanceOf(HotelNotFoundException.class);
  }

  @Requirement("RIA-3823")
  @Test
  void shouldRefuseManagerEditingAnotherHotel() {
    when(hotels.findAll())
        .thenReturn(
            List.of(
                new HotelSummary(CENTRO, "Marés Centro"), new HotelSummary(PRAIA, "Marés Praia")));

    assertThatThrownBy(() ->
            service.change(PRAIA, Set.of(VehicleType.E_BIKE), HotelRuleEditor.managerOf(CENTRO)))
        .isInstanceOf(HotelRuleAccessDeniedException.class);
  }

  @Requirement("RIA-3823")
  @Test
  void shouldUpdateExistingRule() {
    var existing =
        HotelVehicleTypeRule.create(CENTRO, Set.of(VehicleType.E_BIKE), NOW.minusSeconds(60));
    when(hotels.findAll()).thenReturn(List.of(new HotelSummary(CENTRO, "Marés Centro")));
    when(rules.findByIdForUpdate(CENTRO)).thenReturn(Optional.of(existing));
    when(rules.saveAndFlush(any(HotelVehicleTypeRule.class))).thenAnswer(inv -> inv.getArgument(0));

    var updated =
        service.change(CENTRO, Set.of(VehicleType.E_SCOOTER), HotelRuleEditor.managerOf(CENTRO));

    assertThat(updated.allowedTypes()).containsExactly(VehicleType.E_SCOOTER);
    assertThat(updated.updatedAt()).isEqualTo(NOW);
  }

  @Requirement("RIA-3823")
  @Test
  void shouldDefaultToAllowedWhenHotelHasNoRuleRow() {
    when(rules.findById(CENTRO)).thenReturn(Optional.empty());

    assertThat(service.isAllowed(CENTRO, VehicleType.E_SCOOTER)).isTrue();
    assertThat(service.isAllowed(CENTRO, null)).isFalse();
    assertThat(service.allowedTypesFor(CENTRO))
        .containsExactlyInAnyOrder(VehicleType.E_BIKE, VehicleType.E_SCOOTER);
  }
}
