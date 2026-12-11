package com.riaride.backoffice.internal.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.springframework.data.domain.Persistable;

/**
 * A route the hotel group suggests to guests (RIA-115): an ordered list of hubs that starts at a
 * hotel's hub and comes back to the same hotel (Product Owner, 2 December), published when saved.
 *
 * <p>The stops are checked first, so a request with no stops is told about them before its name.
 *
 * <p>A deleted route (RIA-1149) keeps its row and every query of the entity leaves it out.
 */
@Entity
@Table(name = "suggested_route")
@SQLRestriction("removed_at is null")
public class SuggestedRoute implements Persistable<UUID> {

  public static final int MIN_STOPS = 3;
  public static final int MAX_STOPS = 12;
  public static final int MAX_NAME_LENGTH = 80;

  private static final String HUB_IDS = "hubIds";

  @Id private UUID id;

  @Column(nullable = false, length = MAX_NAME_LENGTH)
  private String name;

  // The hotel the route starts from and comes back to.
  @Column(name = "hotel_id", nullable = false)
  private UUID hotelId;

  @Column(name = "published_at", nullable = false, updatable = false)
  private Instant publishedAt;

  @ElementCollection
  @CollectionTable(name = "route_stop", joinColumns = @JoinColumn(name = "route_id"))
  @OrderColumn(name = "position")
  @Column(name = "hub_id", nullable = false)
  private List<UUID> hubIds = new ArrayList<>();

  @Column(name = "removed_at")
  private Instant removedAt;

  // The id is assigned in the domain, so JPA cannot tell a new route from an existing one.
  @Transient private boolean isNew;

  /** Creates an empty route for JPA. */
  protected SuggestedRoute() {
    // for JPA
  }

  private SuggestedRoute(String name, UUID hotelId, List<UUID> hubIds, Instant publishedAt) {
    this.id = UUID.randomUUID();
    this.name = name;
    this.hotelId = hotelId;
    this.hubIds = new ArrayList<>(hubIds);
    this.publishedAt = publishedAt;
    this.isNew = true;
  }

  /**
   * Creates a new route with a fresh id, from the hotel of its first stop.
   *
   * <p>A route has from {@value #MIN_STOPS} to {@value #MAX_STOPS} stops, starts at a hotel's hub,
   * ends at the same hotel and never visits the same hub twice in a row. Its name is trimmed and
   * must have from 1 to {@value #MAX_NAME_LENGTH} characters.
   *
   * @param name the route's name
   * @param stops the stops in order, with their hotels
   * @param at when the route is published
   * @return the new route, not yet saved
   * @throws InvalidRouteException if the stops break a rule (field {@code hubIds}), checked first,
   *     or the name does (field {@code name})
   */
  public static SuggestedRoute publish(String name, List<RouteHub> stops, Instant at) {
    checkStops(stops);
    var trimmed = name == null ? "" : name.trim();
    if (trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
      throw new InvalidRouteException("name", "Give the route a name of up to 80 characters.");
    }
    return new SuggestedRoute(
        trimmed, stops.getFirst().hotelId(), stops.stream().map(RouteHub::hubId).toList(), at);
  }

  /**
   * Takes the name, hotel and stops of a draft, which {@link #publish} has checked (RIA-1149). The
   * id and the publication time stay.
   */
  public void revise(SuggestedRoute draft) {
    this.name = draft.name;
    this.hotelId = draft.hotelId;
    this.hubIds.clear();
    this.hubIds.addAll(draft.hubIds);
  }

  /** Deletes the route (RIA-1149). */
  public void remove(Instant at) {
    this.removedAt = at;
  }

  private static void checkStops(List<RouteHub> stops) {
    if (stops == null || stops.size() < MIN_STOPS || stops.size() > MAX_STOPS) {
      throw new InvalidRouteException(HUB_IDS, "A route has from 3 to 12 stops.");
    }
    var hotel = stops.getFirst().hotelId();
    if (hotel == null) {
      throw new InvalidRouteException(HUB_IDS, "A route starts at a hotel's hub.");
    }
    if (!hotel.equals(stops.getLast().hotelId())) {
      throw new InvalidRouteException(HUB_IDS, "A route ends at the hotel it starts from.");
    }
    for (var i = 1; i < stops.size(); i++) {
      if (Objects.equals(stops.get(i - 1).hubId(), stops.get(i).hubId())) {
        throw new InvalidRouteException(HUB_IDS, "Two stops in a row cannot be the same hub.");
      }
    }
  }

  @Override
  public UUID getId() {
    return id;
  }

  @Override
  public boolean isNew() {
    return isNew;
  }

  @PostLoad
  @PostPersist
  void markNotNew() {
    this.isNew = false;
  }

  public String getName() {
    return name;
  }

  public UUID getHotelId() {
    return hotelId;
  }

  public Instant getPublishedAt() {
    return publishedAt;
  }

  public Instant getRemovedAt() {
    return removedAt;
  }

  public List<UUID> getHubIds() {
    return List.copyOf(hubIds);
  }
}
