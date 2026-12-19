package com.riaride.maintenance.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.data.domain.Persistable;

/**
 * A ticket for a faulty bike, to be repaired before its SLA deadline (RIA-92).
 *
 * <p>The deadline is the opening time plus the SLA, a fixed duration (24 hours), so it does not
 * depend on the time zone. An open ticket is given to one technician, identified by their Keycloak
 * user id, and can be given to another one (RIA-93); it stays open. That technician closes it after
 * the repair (RIA-94). A ticket still open when its deadline is reached is out of SLA from that
 * exact moment (RIA-95, Product Owner decision); the mark is set once and kept.
 */
@Entity
@Table(name = "maintenance_ticket")
public class MaintenanceTicket implements Persistable<UUID> {

  public static final int MAX_DESCRIPTION_LENGTH = 500;

  public static final int MAX_RESOLUTION_NOTE_LENGTH = 500;

  /** The fault code identifying a battery maintenance ticket (RIA-3822). */
  public static final String BATTERY_FAULT_CODE = "BATTERY";

  private static final int MAX_FAULT_CODE_LENGTH = 20;

  // A Keycloak user id: a canonical lowercase UUID, 36 characters with hyphens (RIA-93).
  private static final Pattern TECHNICIAN_ID =
      Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

  @Id private UUID id;

  @Column(name = "vehicle_id", nullable = false, updatable = false)
  private UUID vehicleId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, updatable = false)
  private TicketSource source;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private TicketStatus status;

  @Column(nullable = false, updatable = false, length = MAX_DESCRIPTION_LENGTH)
  private String description;

  @Column(name = "opened_at", nullable = false, updatable = false)
  private Instant openedAt;

  @Column(name = "sla_due_at", nullable = false, updatable = false)
  private Instant slaDueAt;

  // Null until the ticket is first assigned (RIA-93); both are set together.
  @Column(name = "technician_id", length = 36)
  private String technicianId;

  @Column(name = "assigned_at")
  private Instant assignedAt;

  // Null while the ticket is open; set once, when its technician closes it (RIA-94). The KPIs
  // compute the time to repair from it (RIA-118).
  @Column(name = "resolved_at")
  private Instant resolvedAt;

  // What the technician wrote about the repair when closing the ticket; null while it is open and
  // when nothing was written (RIA-1145).
  @Column(name = "resolution_note", length = MAX_RESOLUTION_NOTE_LENGTH)
  private String resolutionNote;

  // Null until the ticket is marked out of SLA (RIA-95): by SlaBreachJob while it is open, or when
  // it is closed at or after its deadline. Never changed once set.
  @Column(name = "out_of_sla_at")
  private Instant outOfSlaAt;

  // The telemetry message that reported the fault; null for an operator's ticket (RIA-97). It
  // identifies the fault, so a redelivered message opens no second ticket.
  @Column(name = "fault_message_id", updatable = false)
  private UUID faultMessageId;

  // The fault code the bike reported (BRAKES, FLAT_TYRE, BATTERY, LOCK, LIGHTS), or BATTERY when
  // an operator opens a battery ticket (RIA-97, RIA-3822); null for a general operator ticket.
  @Column(name = "fault_code", updatable = false, length = MAX_FAULT_CODE_LENGTH)
  private String faultCode;

  // Whether the technician closed this battery ticket by recording a battery swap (RIA-3822).
  @Column(name = "battery_swapped", nullable = false)
  private boolean batterySwapped;

  // The trip and pass of the guest who used the bike just before the ticket was opened, linked by
  // the trips module (RIA-114); both null for a ticket linked to no guest. Set together, once.
  @Column(name = "trip_id")
  private UUID tripId;

  @Column(name = "pass_id")
  private UUID passId;

  // Whether the technician attributed the damage to that guest when closing the ticket (RIA-114).
  @Column(name = "damage_attributed", nullable = false)
  private boolean damageAttributed;

  // The id is assigned in the domain, so JPA cannot tell a new ticket from an existing one.
  @Transient private boolean isNew;

  /** Creates an empty ticket for JPA. */
  protected MaintenanceTicket() {
    // for JPA
  }

  private MaintenanceTicket(
      UUID vehicleId,
      TicketSource source,
      UUID faultMessageId,
      String faultCode,
      String description,
      Instant now,
      Duration sla) {
    this.id = UUID.randomUUID();
    this.vehicleId = vehicleId;
    this.source = source;
    this.faultMessageId = faultMessageId;
    this.faultCode = faultCode;
    this.status = TicketStatus.OPEN;
    this.description = description;
    this.openedAt = now;
    this.slaDueAt = now.plus(sla);
    this.isNew = true;
  }

  /**
   * Opens a ticket for a fault an operator reports on a bike.
   *
   * <p>Whether the bike can be taken out of service is the fleet module's rule, checked in the same
   * transaction (OpenTicketService).
   *
   * @param now the opening time
   * @param sla how long the ticket has to be resolved; the deadline is {@code now} plus it
   * @throws IllegalArgumentException when the bike, the opening time or the SLA is null
   * @throws InvalidTicketException when the description is empty or too long once stripped
   */
  public static MaintenanceTicket openByOperator(
      UUID vehicleId, String description, Instant now, Duration sla) {
    return openByOperator(vehicleId, description, null, now, sla);
  }

  /**
   * Opens a ticket for a fault an operator reports on a bike, optionally marking it as a battery
   * ticket ({@code faultCode = "BATTERY"}, RIA-3822).
   *
   * @param faultCode optional fault code ({@code null}, blank, or {@code "BATTERY"})
   * @throws IllegalArgumentException when the bike, the opening time or the SLA is null
   * @throws InvalidTicketException when the description or fault code is invalid
   */
  public static MaintenanceTicket openByOperator(
      UUID vehicleId, String description, String faultCode, Instant now, Duration sla) {
    if (vehicleId == null || now == null || sla == null) {
      throw new IllegalArgumentException("A ticket needs a bike, an opening time and an SLA");
    }
    return new MaintenanceTicket(
        vehicleId,
        TicketSource.OPERATOR,
        null,
        validOperatorFaultCode(faultCode),
        validDescription(description),
        now,
        sla);
  }

  /**
   * Checks an optional operator fault code and returns {@code null} or {@link #BATTERY_FAULT_CODE}
   * (RIA-3822).
   *
   * @throws InvalidTicketException when the fault code is present and not {@code BATTERY}
   */
  public static String validOperatorFaultCode(String faultCode) {
    var trimmed = faultCode == null ? "" : faultCode.strip();
    if (trimmed.isEmpty()) {
      return null;
    }
    if (!BATTERY_FAULT_CODE.equals(trimmed)) {
      throw new InvalidTicketException(
          "faultCode", "An operator ticket fault code can only be BATTERY.");
    }
    return BATTERY_FAULT_CODE;
  }

  /**
   * Opens a ticket for a problem a guest reports with the bike of their trip (RIA-133).
   *
   * @param now the opening time
   * @param sla how long the ticket has to be resolved; the deadline is {@code now} plus it
   * @throws IllegalArgumentException when the bike, the opening time or the SLA is null
   * @throws InvalidTicketException when the description is empty or too long once stripped
   */
  public static MaintenanceTicket openByGuest(
      UUID vehicleId, String description, Instant now, Duration sla) {
    if (vehicleId == null || now == null || sla == null) {
      throw new IllegalArgumentException("A ticket needs a bike, an opening time and an SLA");
    }
    return new MaintenanceTicket(
        vehicleId, TicketSource.GUEST, null, null, validDescription(description), now, sla);
  }

  /**
   * A bike reports a fault through telemetry (RIA-97). The description is the fault code followed
   * by the bike's text, cut to the maximum length; with no text it is the code alone.
   */
  public static MaintenanceTicket openFromTelemetry(
      UUID vehicleId,
      UUID faultMessageId,
      String faultCode,
      String description,
      Instant now,
      Duration sla) {
    if (vehicleId == null
        || faultMessageId == null
        || faultCode == null
        || now == null
        || sla == null) {
      throw new IllegalArgumentException(
          "A telemetry ticket needs a bike, a fault message, a fault code, a time and an SLA");
    }
    var text = description == null ? "" : description.strip();
    var full = text.isEmpty() ? faultCode : faultCode + ": " + text;
    var cut = full.substring(0, Math.min(full.length(), MAX_DESCRIPTION_LENGTH));
    return new MaintenanceTicket(
        vehicleId,
        TicketSource.TELEMETRY,
        faultMessageId,
        faultCode,
        validDescription(cut),
        now,
        sla);
  }

  /**
   * Checks a fault description and returns it stripped of surrounding whitespace.
   *
   * <p>Also used before the bike is touched, so that an invalid request changes nothing.
   *
   * @throws InvalidTicketException when the description is null, or empty or longer than {@link
   *     #MAX_DESCRIPTION_LENGTH} characters once stripped
   */
  public static String validDescription(String description) {
    var trimmed = description == null ? "" : description.strip();
    if (trimmed.isEmpty() || trimmed.length() > MAX_DESCRIPTION_LENGTH) {
      throw new InvalidTicketException(
          "description", "A fault description has 1 to " + MAX_DESCRIPTION_LENGTH + " characters.");
    }
    return trimmed;
  }

  /**
   * Checks a resolution note (RIA-1145) and returns it stripped of surrounding whitespace, or null
   * when there is none: the note is optional.
   *
   * @throws InvalidTicketException when the note is longer than {@link #MAX_RESOLUTION_NOTE_LENGTH}
   *     characters once stripped, or holds the NUL character, which the database cannot store
   */
  public static String validResolutionNote(String note) {
    var trimmed = note == null ? "" : note.strip();
    if (trimmed.length() > MAX_RESOLUTION_NOTE_LENGTH || trimmed.indexOf('\0') >= 0) {
      throw new InvalidTicketException(
          "resolutionNote",
          "A resolution note has at most " + MAX_RESOLUTION_NOTE_LENGTH + " characters.");
    }
    return trimmed.isEmpty() ? null : trimmed;
  }

  /**
   * Checks a technician id and returns it unchanged.
   *
   * <p>A technician id comes from the request and goes into the identity provider's request path,
   * so only a canonical lowercase UUID is accepted. The message never repeats the rejected value.
   *
   * @throws InvalidTicketException when the id is null or not a canonical lowercase UUID
   */
  public static String validTechnicianId(String technicianId) {
    if (technicianId == null || !TECHNICIAN_ID.matcher(technicianId).matches()) {
      throw new InvalidTicketException(
          "technicianId", "A technician id is a user id: a lowercase UUID of 36 characters.");
    }
    return technicianId;
  }

  /**
   * Gives the open ticket to the technician; the ticket stays OPEN.
   *
   * <p>Whether the user is a technician is the accounts module's answer, checked before
   * (AssignTechnicianService). Assigning the technician it already has changes nothing, so the time
   * to repair is not reset (Product Owner, 29 November 2026); another technician replaces the
   * previous one, from now.
   *
   * @throws IllegalArgumentException when the technician or the time is null
   * @throws TicketNotOpenException when the ticket is closed
   */
  public void assignTo(String technicianId, Instant now) {
    if (technicianId == null || now == null) {
      throw new IllegalArgumentException("An assignment needs a technician and a time");
    }
    if (status != TicketStatus.OPEN) {
      throw new TicketNotOpenException();
    }
    if (technicianId.equals(this.technicianId)) {
      return;
    }
    this.technicianId = technicianId;
    this.assignedAt = now;
  }

  /**
   * Closes the ticket after the repair, at the request of the technician it is assigned to
   * (RIA-94).
   *
   * <p>Being that technician is checked before the status, so another technician gets the same
   * answer whether the ticket is open or closed. A second close is refused and keeps the first
   * resolution time, which the time-to-repair KPI uses. Whether the bike returns to service is
   * decided by CloseTicketService.
   *
   * @param resolutionNote what was repaired, or null or blank for no note (RIA-1145)
   * @throws IllegalArgumentException when the technician or the time is null
   * @throws InvalidTicketException when the note is not a valid resolution note
   * @throws NotAssignedTechnicianException when the ticket is not assigned to this technician
   * @throws TicketNotOpenException when the ticket is already closed
   */
  public void close(String technicianId, Instant now, String resolutionNote) {
    close(technicianId, now, resolutionNote, false);
  }

  /**
   * Closes the ticket like {@link #close(String, Instant, String)}, and records whether the
   * technician attributes the damage to the guest the ticket is linked to (RIA-114).
   *
   * @param damageAttributed whether the guest is responsible for the damage
   * @throws InvalidTicketException when damage is attributed on a ticket linked to no pass, checked
   *     after the technician and the status, before anything changes
   */
  public void close(
      String technicianId, Instant now, String resolutionNote, boolean damageAttributed) {
    if (technicianId == null || now == null) {
      throw new IllegalArgumentException("A close needs a technician and a time");
    }
    if (!technicianId.equals(this.technicianId)) {
      throw new NotAssignedTechnicianException();
    }
    if (status != TicketStatus.OPEN) {
      throw new TicketNotOpenException("Only an open ticket can be closed.");
    }
    var validNote = validResolutionNote(resolutionNote);
    if (damageAttributed && passId == null) {
      throw new InvalidTicketException(
          "damageAttributedToGuest", "Damage can be attributed only on a ticket linked to a pass.");
    }
    this.resolutionNote = validNote;
    this.damageAttributed = damageAttributed;
    this.status = TicketStatus.CLOSED;
    this.resolvedAt = now;
    // Closed late before the job marked it: still out of SLA, never counted as in time (RIA-95).
    if (outOfSlaAt == null && !now.isBefore(slaDueAt)) {
      this.outOfSlaAt = now;
    }
  }

  /**
   * Closes a battery ticket by recording a battery swap, at the request of the technician it is
   * assigned to (RIA-3822).
   *
   * @param technicianId the Keycloak user id of the technician recording the swap
   * @param now the time of the swap
   * @param resolutionNote optional note on the swap, or null or blank for no note
   * @throws IllegalArgumentException when the technician or the time is null
   * @throws InvalidTicketException when the note is not a valid resolution note
   * @throws NotAssignedTechnicianException when the ticket is not assigned to this technician
   * @throws TicketNotOpenException when the ticket is already closed
   * @throws NotABatteryTicketException when the ticket is not a battery ticket
   */
  public void closeWithBatterySwap(String technicianId, Instant now, String resolutionNote) {
    if (technicianId == null || now == null) {
      throw new IllegalArgumentException("A battery swap needs a technician and a time");
    }
    if (!technicianId.equals(this.technicianId)) {
      throw new NotAssignedTechnicianException();
    }
    if (status != TicketStatus.OPEN) {
      throw new TicketNotOpenException("Only an open ticket can record a battery swap.");
    }
    if (!isBatteryTicket()) {
      throw new NotABatteryTicketException();
    }
    this.resolutionNote = validResolutionNote(resolutionNote);
    this.batterySwapped = true;
    this.status = TicketStatus.CLOSED;
    this.resolvedAt = now;
    if (outOfSlaAt == null && !now.isBefore(slaDueAt)) {
      this.outOfSlaAt = now;
    }
  }

  /** Whether this ticket is a battery ticket ({@code faultCode == "BATTERY"}, RIA-3822). */
  public boolean isBatteryTicket() {
    return BATTERY_FAULT_CODE.equals(faultCode);
  }

  /** Whether this ticket was closed by recording a battery swap (RIA-3822). */
  public boolean isBatterySwapped() {
    return batterySwapped;
  }

  /**
   * Links the ticket to the trip and pass of the guest who used the bike before it was opened
   * (RIA-114).
   *
   * <p>The first link is kept, and a closed ticket is not linked.
   *
   * @return whether this call linked the ticket
   * @throws IllegalArgumentException when the trip or the pass is null
   */
  public boolean linkToTrip(UUID tripId, UUID passId) {
    if (tripId == null || passId == null) {
      throw new IllegalArgumentException("A link needs a trip and a pass");
    }
    if (status != TicketStatus.OPEN || this.passId != null) {
      return false;
    }
    this.tripId = tripId;
    this.passId = passId;
    return true;
  }

  /** The trip the ticket is linked to, or null (RIA-114). */
  public UUID getTripId() {
    return tripId;
  }

  /** The pass the ticket is linked to, or null (RIA-114). */
  public UUID getPassId() {
    return passId;
  }

  /** Whether the technician attributed the damage to the guest (RIA-114). */
  public boolean isDamageAttributed() {
    return damageAttributed;
  }

  /**
   * Marks the ticket out of SLA if it is still open and its deadline has been reached, the exact
   * deadline included (RIA-95). A ticket closed, already marked or still within its deadline is
   * left as it is.
   *
   * @param now the time of the check, which becomes the time of the mark
   * @return whether the ticket was marked by this call
   */
  public boolean markOutOfSla(Instant now) {
    if (now == null) {
      throw new IllegalArgumentException("A mark needs a time");
    }
    if (status != TicketStatus.OPEN || outOfSlaAt != null || now.isBefore(slaDueAt)) {
      return false;
    }
    this.outOfSlaAt = now;
    return true;
  }

  /**
   * Whether the ticket went past its SLA deadline (RIA-95).
   *
   * @return true once the ticket has been marked out of SLA
   */
  public boolean isOutOfSla() {
    return outOfSlaAt != null;
  }

  /**
   * When the platform marked the ticket out of SLA (RIA-95).
   *
   * @return the time of the mark, or null for a ticket within its deadline or resolved in time
   */
  public Instant getOutOfSlaAt() {
    return outOfSlaAt;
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

  public UUID getVehicleId() {
    return vehicleId;
  }

  public TicketSource getSource() {
    return source;
  }

  public UUID getFaultMessageId() {
    return faultMessageId;
  }

  public String getFaultCode() {
    return faultCode;
  }

  public TicketStatus getStatus() {
    return status;
  }

  public String getDescription() {
    return description;
  }

  public Instant getOpenedAt() {
    return openedAt;
  }

  public Instant getSlaDueAt() {
    return slaDueAt;
  }

  public String getTechnicianId() {
    return technicianId;
  }

  public Instant getAssignedAt() {
    return assignedAt;
  }

  public Instant getResolvedAt() {
    return resolvedAt;
  }

  public String getResolutionNote() {
    return resolutionNote;
  }
}
