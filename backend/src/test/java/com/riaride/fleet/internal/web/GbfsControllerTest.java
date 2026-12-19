package com.riaride.fleet.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.internal.application.GbfsFeedService;
import com.riaride.fleet.internal.application.GbfsFeedService.Place;
import com.riaride.fleet.internal.application.GbfsFeedService.Places;
import com.riaride.fleet.internal.application.GbfsFeedService.Snapshot;
import com.riaride.fleet.internal.application.GbfsFeedService.Station;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

// Unit test (Surefire): the GBFS feed's links (RIA-1116). Behind the frontend's nginx the request
// names the backend's internal host, so with riaride.gbfs.public-url set (GBFS_PUBLIC_URL, which
// both Compose files pass) the discovery file links to the public address; without it, to the
// request's. Station names come in every language system_information declares, and the files that
// list no bike do not read the bikes.
class GbfsControllerTest {

  private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");
  private static final String PUBLIC_URL = "https://riaride.example.com";
  private static final UUID FAROL = UUID.fromString("00000000-0000-0000-0000-00000000b001");

  private final GbfsFeedService feed = mock(GbfsFeedService.class);

  @AfterEach
  void clearRequest() {
    RequestContextHolder.resetRequestAttributes();
  }

  private static List<String> urls(GbfsController controller) {
    return controller.discovery().data().feeds().stream().map(GbfsController.Feed::url).toList();
  }

  @Requirement("RIA-53")
  @Test
  void shouldLinkEveryFileAtThePublicAddressWhenItIsSet() {
    when(feed.now()).thenReturn(NOW);

    assertThat(urls(new GbfsController(feed, PUBLIC_URL)))
        .containsExactly(
            PUBLIC_URL + "/api/v1/gbfs/system_information.json",
            PUBLIC_URL + "/api/v1/gbfs/vehicle_types.json",
            PUBLIC_URL + "/api/v1/gbfs/station_information.json",
            PUBLIC_URL + "/api/v1/gbfs/station_status.json");
  }

  // Without a public address the links name the host the request reached, here the backend's
  // internal one, which is why the deployment must set it.
  @Requirement("RIA-53")
  @Test
  void shouldLinkEveryFileAtTheRequestsAddressWhenNoPublicAddressIsSet() {
    when(feed.now()).thenReturn(NOW);
    var request = new MockHttpServletRequest("GET", "/api/v1/gbfs/gbfs.json");
    request.setServerName("backend");
    request.setServerPort(8080);
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

    assertThat(urls(new GbfsController(feed, "")))
        .first()
        .isEqualTo("http://backend:8080/api/v1/gbfs/system_information.json");
  }

  // GBFS v3.0: every translatable field in each language of system_information (pt and en).
  @Requirement("RIA-53")
  @Test
  void shouldNameEachStationInEveryLanguageOfTheSystem() {
    when(feed.now()).thenReturn(NOW);
    when(feed.places())
        .thenReturn(new Places(NOW, List.of(new Place(FAROL, "Farol da Barra", 40.64, -8.75, 6))));
    var controller = new GbfsController(feed, PUBLIC_URL);

    var languages = controller.systemInformation().data().languages();
    var names = controller.stationInformation().data().stations().getFirst().name();

    assertThat(names)
        .extracting(GbfsController.Text::language)
        .containsExactlyElementsOf(languages);
    assertThat(names).extracting(GbfsController.Text::text).containsOnly("Farol da Barra");
  }

  // Only station_status needs the bikes; the other files are public too, so they read no more
  // than they show.
  @Requirement("RIA-53")
  @Test
  void shouldReadTheBikesOnlyForTheStationStatus() {
    when(feed.now()).thenReturn(NOW);
    when(feed.places()).thenReturn(new Places(NOW, List.of()));
    var controller = new GbfsController(feed, PUBLIC_URL);

    controller.discovery();
    controller.systemInformation();
    controller.vehicleTypes();
    controller.stationInformation();

    verify(feed, never()).snapshot();
  }

  @Requirement("RIA-53")
  @Test
  void shouldExposeTtlAndLastUpdatedOnEveryFeed() {
    when(feed.now()).thenReturn(NOW);
    when(feed.places()).thenReturn(new Places(NOW, List.of()));
    when(feed.snapshot()).thenReturn(new Snapshot(NOW, List.of()));
    var controller = new GbfsController(feed, PUBLIC_URL);

    assertThat(controller.discovery().ttl()).isEqualTo(GbfsController.TTL);
    assertThat(controller.discovery().lastUpdated()).isEqualTo(NOW.toString());
    assertThat(controller.systemInformation().ttl()).isEqualTo(GbfsController.TTL);
    assertThat(controller.systemInformation().lastUpdated()).isEqualTo(NOW.toString());
    assertThat(controller.vehicleTypes().ttl()).isEqualTo(GbfsController.TTL);
    assertThat(controller.vehicleTypes().lastUpdated()).isEqualTo(NOW.toString());
    assertThat(controller.stationInformation().ttl()).isEqualTo(GbfsController.TTL);
    assertThat(controller.stationInformation().lastUpdated()).isEqualTo(NOW.toString());
    assertThat(controller.stationStatus().ttl()).isEqualTo(GbfsController.STATUS_TTL);
    assertThat(controller.stationStatus().lastUpdated()).isEqualTo(NOW.toString());
  }

  @Requirement("RIA-53")
  @Test
  void shouldReturnEmptyStationsWhenNoHubsExist() {
    when(feed.places()).thenReturn(new Places(NOW, List.of()));
    when(feed.snapshot()).thenReturn(new Snapshot(NOW, List.of()));
    var controller = new GbfsController(feed, PUBLIC_URL);

    var information = controller.stationInformation();
    var status = controller.stationStatus();

    assertThat(information.data().stations()).isEmpty();
    assertThat(information.ttl()).isEqualTo(GbfsController.TTL);
    assertThat(information.lastUpdated()).isEqualTo(NOW.toString());
    assertThat(status.data().stations()).isEmpty();
    assertThat(status.ttl()).isEqualTo(GbfsController.STATUS_TTL);
    assertThat(status.lastUpdated()).isEqualTo(NOW.toString());
  }

  @Requirement("RIA-53")
  @Test
  void shouldReportAnEmptyHubAsRentingAndReturningWithAllDocksFree() {
    when(feed.snapshot())
        .thenReturn(
            new Snapshot(
                NOW,
                List.of(new Station(FAROL, "Farol da Barra", 40.64, -8.75, 6, 0, Map.of(), 0, 6))));
    var controller = new GbfsController(feed, PUBLIC_URL);

    var station = controller.stationStatus().data().stations().getFirst();

    assertThat(station.numVehiclesAvailable()).isZero();
    assertThat(station.numVehiclesDisabled()).isZero();
    assertThat(station.numDocksAvailable()).isEqualTo(6);
    assertThat(station.isInstalled()).isTrue();
    assertThat(station.isRenting()).isTrue();
    assertThat(station.isReturning()).isTrue();
    assertThat(station.lastReported()).isEqualTo(NOW.toString());
  }
}
