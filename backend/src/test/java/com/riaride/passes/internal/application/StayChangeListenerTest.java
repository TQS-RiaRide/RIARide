package com.riaride.passes.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.StayCancelled;
import com.riaride.accounts.StayHasPassException;
import com.riaride.accounts.StayShortened;
import com.riaride.passes.internal.domain.Pass;
import com.riaride.passes.internal.domain.PassPrice;
import com.riaride.passes.internal.domain.PassStatus;
import com.riaride.passes.internal.domain.PassType;
import com.riaride.passes.internal.persistence.PassRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): what the passes module does when a stay changes (RIA-1147).
@ExtendWith(MockitoExtension.class)
class StayChangeListenerTest {

  private static final UUID GUEST = UUID.fromString("5b7f0c2e-0d1a-4a7e-9a55-3c2d1e0f4a11");
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneId.of("Europe/Lisbon"));

  @Mock private PassRepository passes;

  private StayChangeListener listener;

  @BeforeEach
  void setUp() {
    listener = new StayChangeListener(passes, CLOCK);
  }

  @Requirement("RIA-1147")
  @Test
  void shouldEndTheOpenPassAtTheEndOfTheNewCheckOutDayInVilaRia() {
    var pass =
        Pass.purchase(
            GUEST,
            new PassPrice(PassType.STAY, 4000, 5000),
            GUEST + ":purchase-1",
            Instant.parse("2026-12-03T00:00:00Z"));
    when(passes.findByGuestIdAndStatusInForUpdate(GUEST, PassStatus.OPEN))
        .thenReturn(Optional.of(pass));

    listener.on(new StayShortened(GUEST, LocalDate.of(2026, 11, 30)));

    assertThat(pass.getStayEndsAt()).isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
  }

  @Requirement("RIA-1147")
  @Test
  void shouldRefuseToCancelTheStayOfAGuestWithAPass() {
    when(passes.existsByGuestId(GUEST)).thenReturn(true);

    assertThatThrownBy(() -> listener.on(new StayCancelled(GUEST)))
        .isInstanceOf(StayHasPassException.class);
  }

  @Requirement("RIA-1147")
  @Test
  void shouldAcceptTheCancellationWhenTheGuestHasNoPass() {
    when(passes.existsByGuestId(GUEST)).thenReturn(false);

    assertThatCode(() -> listener.on(new StayCancelled(GUEST))).doesNotThrowAnyException();
  }
}
