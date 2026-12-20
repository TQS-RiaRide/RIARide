package com.riaride.accounts.internal.domain;

import com.riaride.UuidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * A guest's account: the Keycloak user, linked to the stay whose code they signed up with, or to
 * the one they added on a later visit (RIA-1142).
 *
 * <p>Credentials live in Keycloak only; this table never holds a password.
 */
@Entity
@Table(name = "guest")
public class Guest extends UuidEntity {

  @Column(name = "keycloak_id", nullable = false, updatable = false)
  private String keycloakId;

  @Column(name = "stay_id", nullable = false)
  private UUID stayId;

  @Column(nullable = false)
  private String email;

  @Column(nullable = false)
  private String locale;

  /** Creates an empty guest for JPA. */
  protected Guest() {
    // for JPA
  }

  private Guest(String keycloakId, UUID stayId, String email, String locale) {
    super(UUID.randomUUID());
    this.keycloakId = keycloakId;
    this.stayId = stayId;
    this.email = email;
    this.locale = locale;
  }

  /**
   * Creates a new guest with a random id, not yet stored.
   *
   * @param keycloakId the guest's Keycloak user id
   * @param stayId the stay whose code the guest signed up with
   * @param email the guest's email
   * @param locale the guest's locale from the sign-up form
   */
  public static Guest signUp(String keycloakId, UUID stayId, String email, String locale) {
    return new Guest(keycloakId, stayId, email, locale);
  }

  /**
   * Links the account to the stay of a new visit. The caller checks that the current stay has ended
   * and that the new one is active and unused.
   *
   * @param nextStayId the stay whose code the returning guest typed
   */
  public void moveTo(UUID nextStayId) {
    this.stayId = nextStayId;
  }

  public String getKeycloakId() {
    return keycloakId;
  }

  public UUID getStayId() {
    return stayId;
  }

  public String getEmail() {
    return email;
  }

  public String getLocale() {
    return locale;
  }
}
