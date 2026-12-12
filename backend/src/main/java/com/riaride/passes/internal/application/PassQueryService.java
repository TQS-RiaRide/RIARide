package com.riaride.passes.internal.application;

import com.riaride.accounts.GuestDirectory;
import com.riaride.passes.internal.domain.Pass;
import com.riaride.passes.internal.domain.PassStatus;
import com.riaride.passes.internal.persistence.PassRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the guest's passes for their dashboard (RIA-107).
 *
 * <p>The current pass is the one open pass a guest may hold (Product Owner decision, RIA-52),
 * whether its payment is in progress, it is paid and unused, or active. A closed pass is not
 * current, but stays in the guest's history, with what was paid and what happened to the deposit
 * (BR5, bug RIA-1140).
 */
@Service
public class PassQueryService {

  private final GuestDirectory guests;
  private final PassRepository passes;

  /** Creates the service with the guest directory and the pass repository. */
  public PassQueryService(GuestDirectory guests, PassRepository passes) {
    this.guests = guests;
    this.passes = passes;
  }

  /**
   * Returns the current pass of the user with the given Keycloak id.
   *
   * @return the open pass, or empty when the user is not a guest or holds no open pass
   */
  @Transactional(readOnly = true)
  public Optional<Pass> currentPass(String keycloakId) {
    return guests
        .findGuestId(keycloakId)
        .flatMap(guestId -> passes.findFirstByGuestIdAndStatusIn(guestId, PassStatus.OPEN));
  }

  /**
   * Returns the passes of the user with the given Keycloak id, closed ones included.
   *
   * @return at most the latest 100, newest first; empty when the user is not a guest
   */
  @Transactional(readOnly = true)
  public List<Pass> passes(String keycloakId) {
    return guests
        .findGuestId(keycloakId)
        .map(passes::findTop100ByGuestIdOrderByCreatedAtDesc)
        .orElseGet(List::of);
  }
}
