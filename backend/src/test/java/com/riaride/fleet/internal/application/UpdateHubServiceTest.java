package com.riaride.fleet.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.HotelDirectory;
import com.riaride.accounts.HotelSummary;
import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.domain.HubKind;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): renaming and moving a hub (RIA-1149). Names stay unique among the hubs.
@ExtendWith(MockitoExtension.class)
class UpdateHubServiceTest {

  private static final UUID MARES_PRAIA = UUID.fromString("00000000-0000-0000-0000-000000000002");

  @Mock private HubRepository hubs;
  @Mock private VehicleRepository vehicles;
  @Mock private HotelDirectory hotels;

  @InjectMocks private UpdateHubService service;

  private Hub givenHub() {
    var hub = Hub.register("Marés Praia", HubKind.HOTEL, MARES_PRAIA, 40.6405, -8.7538, 10);
    when(hubs.findByIdForUpdate(hub.getId())).thenReturn(Optional.of(hub));
    return hub;
  }

  private void givenTheHotel() {
    when(hotels.findAll()).thenReturn(List.of(new HotelSummary(MARES_PRAIA, "Marés Praia")));
  }

  @Requirement("RIA-1149")
  @Test
  void shouldRenameTheHubAndReturnItWithItsHotelAndBikes() {
    var hub = givenHub();
    givenTheHotel();
    when(vehicles.countByHubId(hub.getId())).thenReturn(3L);

    var updated = service.update(hub.getId(), new UpdateHubCommand("Praia Norte", 40.65, -8.75));

    assertThat(updated.hub().getName()).isEqualTo("Praia Norte");
    assertThat(updated.hotelName()).isEqualTo("Marés Praia");
    assertThat(updated.dockedBikes()).isEqualTo(3);
  }

  @Requirement("RIA-1149")
  @Test
  void shouldMoveTheHubWithoutTreatingItsOwnNameAsTaken() {
    var hub = givenHub();
    givenTheHotel();

    service.update(hub.getId(), new UpdateHubCommand("Marés Praia", 40.65, -8.75));

    assertThat(hub.getLatitude()).isEqualTo(40.65);
    verify(hubs, never()).existsByName("Marés Praia");
  }

  @Requirement("RIA-1149")
  @Test
  void shouldRefuseTheNameOfAnotherHub() {
    var hub = givenHub();
    when(hubs.existsByName("Farol da Ria")).thenReturn(true);

    assertThatThrownBy(
            () -> service.update(hub.getId(), new UpdateHubCommand("Farol da Ria", 40.65, -8.75)))
        .isInstanceOf(HubNameAlreadyInUseException.class);
  }

  @Requirement("RIA-1149")
  @Test
  void shouldRefuseAnUnknownHub() {
    var id = UUID.randomUUID();
    when(hubs.findByIdForUpdate(id)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.update(id, new UpdateHubCommand("Praia", 40.65, -8.75)))
        .isInstanceOf(HubNotFoundException.class);
  }
}
