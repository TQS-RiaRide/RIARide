package com.riaride.passes.internal.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.maintenance.TicketResolved;
import com.riaride.passes.internal.domain.DepositAlreadySettledException;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): a closed ticket linked to a guest's pass withholds the deposit only when
// the technician attributed the damage to the guest (RIA-114).
@ExtendWith(MockitoExtension.class)
class TicketResolvedListenerTest {

  private static final UUID TICKET = UUID.fromString("00000000-0000-0000-0000-0000000a0941");
  private static final UUID PASS = UUID.fromString("00000000-0000-0000-0000-0000000b0001");

  @Mock private DepositSettlementService deposits;

  private TicketResolvedListener listener;

  @BeforeEach
  void setUp() {
    listener = new TicketResolvedListener(deposits);
  }

  @Requirement("RIA-114")
  @Test
  void shouldRecordTheDamageOnThePassWhenItIsAttributedToTheGuest() {
    listener.on(new TicketResolved(TICKET, PASS, true));

    verify(deposits).recordDamage(PASS);
  }

  @Requirement("RIA-114")
  @Test
  void shouldLeaveThePassAloneWhenNoDamageIsAttributed() {
    listener.on(new TicketResolved(TICKET, PASS, false));

    verifyNoInteractions(deposits);
  }

  @Requirement("RIA-114")
  @Test
  void shouldPropagateRefusalWhenDepositIsAlreadySettled() {
    doThrow(new DepositAlreadySettledException("already settled"))
        .when(deposits)
        .recordDamage(PASS);

    assertThatThrownBy(() -> listener.on(new TicketResolved(TICKET, PASS, true)))
        .isInstanceOf(DepositAlreadySettledException.class);
  }
}
