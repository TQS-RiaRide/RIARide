package com.riaride.fleet.internal.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.riaride.fleet.internal.application.GbfsFeedService;
import com.riaride.fleet.internal.application.GbfsFeedService.Place;
import com.riaride.fleet.internal.application.GbfsFeedService.Station;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import org.springframework.web.util.UriComponentsBuilder;

// The public GBFS v3.0 feed of the network (RIA-1116): hubs as stations, with their bikes and free
// docks, for trip planners and other mobility apps. It needs no login (SecurityConfiguration), as
// GBFS feeds are public, and it holds no personal data. GbfsFeedIT validates every file against
// the official GBFS v3.0 JSON schemas (QA Manual T9). The empty @SecurityRequirements tells the
// OpenAPI document (RIA-107) that no token is needed, overriding the global bearer token.
@SecurityRequirements
@RestController
@RequestMapping("/api/v1/gbfs")
class GbfsController {

  static final String VERSION = "3.0";

  // Seconds a reader may keep a file. The stations' status changes with every trip.
  static final int TTL = 60;
  static final int STATUS_TTL = 0;

  // Vehicle types of the fleet (VehicleType.E_BIKE, VehicleType.E_SCOOTER).
  static final String E_BIKE = "e_bike";
  static final String E_SCOOTER = "e_scooter";

  // Nominal ranges of fully charged vehicles, which GBFS requires for electric types.
  static final int E_BIKE_MAX_RANGE_METERS = 50_000;
  static final int E_SCOOTER_MAX_RANGE_METERS = 30_000;

  private static final List<String> FEEDS =
      List.of("system_information", "vehicle_types", "station_information", "station_status");

  private final GbfsFeedService feed;
  private final String publicUrl;

  // publicUrl: the address the public reaches the API at, such as https://riaride.example (no
  // trailing slash), from GBFS_PUBLIC_URL, which both Compose files set. Behind the frontend's
  // nginx the request names the backend's internal host, so the feed's links would be wrong; when
  // it is empty, the links use the request's address, which is right when the backend is called
  // directly.
  GbfsController(GbfsFeedService feed, @Value("${riaride.gbfs.public-url:}") String publicUrl) {
    this.feed = feed;
    this.publicUrl = publicUrl;
  }

  @GetMapping("/gbfs.json")
  Document<Discovery> discovery() {
    var base =
        (publicUrl.isBlank()
                ? ServletUriComponentsBuilder.fromCurrentContextPath()
                : UriComponentsBuilder.fromUriString(publicUrl))
            .path("/api/v1/gbfs/");
    var feeds =
        FEEDS.stream()
            .map(name -> new Feed(name, base.cloneBuilder().path(name + ".json").toUriString()))
            .toList();
    return document(feed.now(), TTL, new Discovery(feeds));
  }

  @GetMapping("/system_information.json")
  Document<SystemInformation> systemInformation() {
    return document(
        feed.now(),
        TTL,
        new SystemInformation(
            "riaride-vila-ria",
            List.of("pt", "en"),
            List.of(new Text("RiaRide", "pt"), new Text("RiaRide", "en")),
            List.of(
                new Text("RodaLeve Fleet Services", "pt"),
                new Text("RodaLeve Fleet Services", "en")),
            "24/7",
            // A reserved example domain (RFC 2606): the schema's email check needs a known TLD.
            "dados@riaride.example.com",
            "Europe/Lisbon"));
  }

  @GetMapping("/vehicle_types.json")
  Document<VehicleTypes> vehicleTypes() {
    return document(
        feed.now(),
        TTL,
        new VehicleTypes(
            List.of(
                new VehicleType(
                    E_BIKE,
                    "bicycle",
                    "electric_assist",
                    E_BIKE_MAX_RANGE_METERS,
                    List.of(new Text("Bicicleta elétrica", "pt"), new Text("E-bike", "en"))),
                new VehicleType(
                    E_SCOOTER,
                    "scooter_standing",
                    "electric",
                    E_SCOOTER_MAX_RANGE_METERS,
                    List.of(new Text("Trotinete elétrica", "pt"), new Text("E-scooter", "en"))))));
  }

  @GetMapping("/station_information.json")
  Document<Stations<StationInformation>> stationInformation() {
    // The stations' fixed details only, so the bikes are not read.
    var places = feed.places();
    return document(
        places.readAt(),
        TTL,
        new Stations<>(places.places().stream().map(GbfsController::information).toList()));
  }

  @GetMapping("/station_status.json")
  Document<Stations<StationStatus>> stationStatus() {
    var snapshot = feed.snapshot();
    var reportedAt = snapshot.readAt().toString();
    return document(
        snapshot.readAt(),
        STATUS_TTL,
        new Stations<>(
            snapshot.stations().stream().map(station -> status(station, reportedAt)).toList()));
  }

  private static <T> Document<T> document(Instant readAt, int ttl, T data) {
    return new Document<>(readAt.toString(), ttl, VERSION, data);
  }

  // GBFS v3.0 requires a translation in every language system_information declares (pt and en)
  // for each translatable field. A hub's name is a proper name, the same in both.
  private static StationInformation information(Place place) {
    return new StationInformation(
        place.id().toString(),
        List.of(new Text(place.name(), "pt"), new Text(place.name(), "en")),
        place.latitude(),
        place.longitude(),
        place.capacity());
  }

  // A hub always rents and takes back vehicles; a full hub takes none until a slot frees (BR10).
  private static StationStatus status(Station station, String reportedAt) {
    var byType = station.availableByType();
    return new StationStatus(
        station.id().toString(),
        station.availableBikes(),
        List.of(
            new TypeCount(E_BIKE, byType.getOrDefault(com.riaride.fleet.VehicleType.E_BIKE, 0)),
            new TypeCount(
                E_SCOOTER, byType.getOrDefault(com.riaride.fleet.VehicleType.E_SCOOTER, 0))),
        station.disabledBikes(),
        station.freeDocks(),
        true,
        true,
        station.freeDocks() > 0,
        reportedAt);
  }

  record Document<T>(
      @JsonProperty("last_updated") String lastUpdated, int ttl, String version, T data) {}

  record Discovery(List<Feed> feeds) {}

  record Feed(String name, String url) {}

  record Text(String text, String language) {}

  record SystemInformation(
      @JsonProperty("system_id") String systemId,
      List<String> languages,
      List<Text> name,
      List<Text> operator,
      @JsonProperty("opening_hours") String openingHours,
      @JsonProperty("feed_contact_email") String feedContactEmail,
      String timezone) {}

  record VehicleTypes(@JsonProperty("vehicle_types") List<VehicleType> vehicleTypes) {}

  record VehicleType(
      @JsonProperty("vehicle_type_id") String vehicleTypeId,
      @JsonProperty("form_factor") String formFactor,
      @JsonProperty("propulsion_type") String propulsionType,
      @JsonProperty("max_range_meters") int maxRangeMeters,
      List<Text> name) {}

  record Stations<T>(List<T> stations) {}

  record StationInformation(
      @JsonProperty("station_id") String stationId,
      List<Text> name,
      double lat,
      double lon,
      int capacity) {}

  record TypeCount(@JsonProperty("vehicle_type_id") String vehicleTypeId, int count) {}

  record StationStatus(
      @JsonProperty("station_id") String stationId,
      @JsonProperty("num_vehicles_available") int numVehiclesAvailable,
      @JsonProperty("vehicle_types_available") List<TypeCount> vehicleTypesAvailable,
      @JsonProperty("num_vehicles_disabled") int numVehiclesDisabled,
      @JsonProperty("num_docks_available") int numDocksAvailable,
      @JsonProperty("is_installed") boolean isInstalled,
      @JsonProperty("is_renting") boolean isRenting,
      @JsonProperty("is_returning") boolean isReturning,
      @JsonProperty("last_reported") String lastReported) {}
}
