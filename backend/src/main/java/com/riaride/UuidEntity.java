package com.riaride;

import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * Base class for JPA entities whose UUID identifier is assigned in the domain.
 *
 * <p>Implements {@link Persistable} so Spring Data inserts a newly constructed entity instead of
 * checking whether its assigned id already exists.
 */
@MappedSuperclass
public abstract class UuidEntity implements Persistable<UUID> {

  @Id private UUID id;

  // The id is assigned in the domain, so JPA cannot tell a new entity from an existing one.
  @Transient private boolean isNew;

  /** Creates an empty entity; for JPA only. */
  protected UuidEntity() {
    // for JPA
  }

  /**
   * Creates a new entity with the given domain-assigned identifier.
   *
   * @param id the entity's identifier
   */
  protected UuidEntity(UUID id) {
    this.id = id;
    this.isNew = true;
  }

  @Override
  public UUID getId() {
    return id;
  }

  @Override
  public boolean isNew() {
    return isNew;
  }

  /** Marks this entity as persisted so subsequent saves perform an update. */
  @PostLoad
  @PostPersist
  public void markNotNew() {
    this.isNew = false;
  }
}
