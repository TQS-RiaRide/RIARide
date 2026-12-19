import { act, fireEvent, screen, within } from '@testing-library/react';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { NetworkError, ProblemError } from '../../backend/problem';
import type { Ticket } from '../../backend/types';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import { renderApp } from '../../testing/renderApp';

// Closing a ticket (RIA-94): the technician closes a ticket of their own list after the repair,
// the ticket leaves the list and the page says whether the bike is available again. Operators and
// admins cannot close tickets.

requirement('RIA-94');

// jsdom never ends vaul's closing animation, so a closed dialog would stay mounted and keep the
// page behind it hidden from role queries. A browser removes it once the animation ends.
beforeAll(() => {
  const style = document.createElement('style');
  style.textContent =
    '[data-vaul-drawer], [data-vaul-overlay] { animation-name: none !important; }';
  document.head.append(style);
});

const HOUR = 3_600_000;

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

function ticket(id: string, code: string, extra: Partial<Ticket> = {}): Ticket {
  return {
    id,
    vehicleCode: code,
    status: 'OPEN',
    description: `Fault on ${code}`,
    openedAt: new Date(Date.now() - HOUR).toISOString(),
    slaDueAt: new Date(Date.now() + 3 * HOUR).toISOString(),
    vehicleStatus: 'MAINTENANCE',
    maintenancePending: false,
    outOfSla: false,
    technicianId: 'technician',
    assignedAt: new Date(Date.now() - HOUR / 2).toISOString(),
    ...extra,
  };
}

function closed(open: Ticket, extra: Partial<Ticket> = {}): Ticket {
  return {
    ...open,
    status: 'CLOSED',
    vehicleStatus: 'AVAILABLE',
    resolvedAt: new Date().toISOString(),
    ...extra,
  };
}

function demoWith(overrides: Partial<Backend>): Backend {
  return { ...createDemoBackend({ latencyMs: 0 }), ...overrides };
}

async function closeButtonFor(code: string) {
  return screen.findByRole('button', { name: `Close ticket for ${code}` });
}

async function click(button: HTMLElement) {
  await act(async () => {
    fireEvent.click(button);
  });
}

// RIA-1145: a close is confirmed in a dialog before anything is sent.
async function closeTicketFor(code: string) {
  await click(await closeButtonFor(code));
  const dialog = await screen.findByRole('dialog', { name: `Close ticket for ${code}?` });
  await click(within(dialog).getByRole('button', { name: 'Confirm close' }));
}

describe('closing a ticket (technician)', () => {
  it('offers to close each of the technician’s tickets', async () => {
    const backend = demoWith({
      myTickets: async () => [ticket('t-1', 'EB-602'), ticket('t-2', 'EB-233')],
    });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    expect(await closeButtonFor('EB-602')).toBeEnabled();
    expect(await closeButtonFor('EB-233')).toBeEnabled();
  });

  it('closes the ticket, says the bike is available again and drops it from the list', async () => {
    const open = ticket('t-1', 'EB-602');
    let mine = [open];
    const closeTicket = vi.fn(async (ticketId: string) => {
      mine = [];
      return closed(open, { id: ticketId });
    });
    const backend = demoWith({ myTickets: async () => mine, closeTicket });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    await closeTicketFor('EB-602');

    expect(closeTicket).toHaveBeenCalledWith('t-1', undefined);
    expect(await screen.findByRole('status')).toHaveTextContent(
      'Ticket for EB-602 closed. The bike is available again.',
    );
    const panel = await screen.findByRole('region', { name: 'My open tickets' });
    expect(within(panel).queryByText('EB-602')).not.toBeInTheDocument();
  });

  // Another open ticket of the bike keeps it out of service (or it is still on a trip).
  it('does not say the bike is available when it is not', async () => {
    const open = ticket('t-1', 'EB-602');
    const backend = demoWith({
      myTickets: async () => [open],
      closeTicket: async () => closed(open, { vehicleStatus: 'MAINTENANCE' }),
    });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    await closeTicketFor('EB-602');

    const status = await screen.findByRole('status');
    expect(status).toHaveTextContent('Ticket for EB-602 closed.');
    expect(status).not.toHaveTextContent('available');
  });

  it.each([
    [403, 'This ticket is no longer assigned to you.'],
    [409, 'This ticket is already closed.'],
    [404, 'This ticket no longer exists.'],
    [401, 'Your session has ended. Log in again to close the ticket.'],
    [500, 'The ticket could not be closed. Try again.'],
  ])('says why a close answered %i was refused', async (status, message) => {
    const backend = demoWith({
      myTickets: async () => [ticket('t-1', 'EB-602')],
      closeTicket: async () => {
        throw new ProblemError(status, 'Close refused', null, []);
      },
    });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    await closeTicketFor('EB-602');

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(message);
    expect(alert).not.toHaveTextContent('t-1');
  });

  it('says to try again when the platform cannot be reached', async () => {
    const backend = demoWith({
      myTickets: async () => [ticket('t-1', 'EB-602')],
      closeTicket: async () => {
        throw new NetworkError();
      },
    });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    await closeTicketFor('EB-602');

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'The ticket could not be closed right now. Try again in a moment.',
    );
  });

  it('waits for the answer before the ticket can be closed again', async () => {
    let answer: (ticket: Ticket) => void = () => undefined;
    const open = ticket('t-1', 'EB-602');
    const closeTicket = vi.fn(
      () =>
        new Promise<Ticket>((resolve) => {
          answer = resolve;
        }),
    );
    const backend = demoWith({ myTickets: async () => [open], closeTicket });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    const button = await closeButtonFor('EB-602');
    await closeTicketFor('EB-602');
    await click(button);

    expect(button).toBeDisabled();
    expect(closeTicket).toHaveBeenCalledTimes(1);
    await act(async () => {
      answer(closed(open));
    });
  });

  // One close at a time: a second one would replace the first's answer, so the technician could
  // miss that the first was refused.
  it('closes one ticket at a time and says how the first close went', async () => {
    let answer: (ticket: Ticket) => void = () => undefined;
    const first = ticket('t-1', 'EB-602');
    const closeTicket = vi.fn(
      () =>
        new Promise<Ticket>((resolve) => {
          answer = resolve;
        }),
    );
    const backend = demoWith({
      myTickets: async () => [first, ticket('t-2', 'EB-233')],
      closeTicket,
    });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    await closeTicketFor('EB-602');
    const other = await closeButtonFor('EB-233');
    await click(other);

    expect(other).toBeDisabled();
    expect(closeTicket).toHaveBeenCalledTimes(1);
    await act(async () => {
      answer(closed(first));
    });
    expect(await screen.findByRole('status')).toHaveTextContent('Ticket for EB-602 closed.');
    expect(await closeButtonFor('EB-233')).toBeEnabled();
  });
});

describe('confirming a close', () => {
  requirement('RIA-1145');

  async function openDialog(overrides: Partial<Backend> = {}) {
    const closeTicket = vi.fn(async () => closed(ticket('t-1', 'EB-602')));
    const backend = demoWith({
      myTickets: async () => [ticket('t-1', 'EB-602')],
      closeTicket,
      ...overrides,
    });
    await renderApp({ path: '/maintenance', user: 'technician', backend });
    await click(await closeButtonFor('EB-602'));
    const dialog = await screen.findByRole('dialog', { name: 'Close ticket for EB-602?' });
    return { closeTicket, dialog };
  }

  function noteField(dialog: HTMLElement) {
    return within(dialog).getByRole('textbox', { name: 'Resolution note (optional)' });
  }

  it('sends nothing until the close is confirmed', async () => {
    const { closeTicket } = await openDialog();

    expect(closeTicket).not.toHaveBeenCalled();
  });

  it('closes nothing when the technician cancels', async () => {
    const { closeTicket, dialog } = await openDialog();

    await click(within(dialog).getByRole('button', { name: 'Cancel' }));

    expect(closeTicket).not.toHaveBeenCalled();
    expect(await closeButtonFor('EB-602')).toBeEnabled();
  });

  it('sends the resolution note without surrounding spaces', async () => {
    const { closeTicket, dialog } = await openDialog();

    fireEvent.change(noteField(dialog), { target: { value: '  Replaced the chain. ' } });
    await click(within(dialog).getByRole('button', { name: 'Confirm close' }));

    expect(closeTicket).toHaveBeenCalledWith('t-1', 'Replaced the chain.');
  });

  it('limits the note to 500 characters', async () => {
    const { dialog } = await openDialog();

    expect(noteField(dialog)).toHaveAttribute('maxlength', '500');
  });

  it('keeps the note when the close fails, so it need not be written again', async () => {
    const closeTicket = vi.fn(async () => {
      throw new NetworkError();
    });
    const { dialog } = await openDialog({ closeTicket });

    fireEvent.change(noteField(dialog), { target: { value: 'Replaced the chain.' } });
    await click(within(dialog).getByRole('button', { name: 'Confirm close' }));
    await screen.findByRole('alert');
    await click(await closeButtonFor('EB-602'));

    const again = await screen.findByRole('dialog', { name: 'Close ticket for EB-602?' });
    expect(noteField(again)).toHaveValue('Replaced the chain.');
  });
});

describe('attributing damage to the guest', () => {
  requirement('RIA-114');

  const DAMAGE = 'The damage is the guest’s fault: withhold their deposit';

  async function openDialogFor(open: Ticket) {
    const closeTicket = vi.fn(async () => closed(open));
    const backend = demoWith({ myTickets: async () => [open], closeTicket });
    await renderApp({ path: '/maintenance', user: 'technician', backend });
    await click(await closeButtonFor(open.vehicleCode));
    const dialog = await screen.findByRole('dialog', {
      name: `Close ticket for ${open.vehicleCode}?`,
    });
    return { closeTicket, dialog };
  }

  it('offers the option only on a ticket linked to a guest', async () => {
    const { dialog } = await openDialogFor(ticket('t-1', 'EB-602'));

    expect(within(dialog).queryByRole('checkbox', { name: DAMAGE })).not.toBeInTheDocument();
  });

  it('closes with no damage attributed unless the technician ticks the option', async () => {
    const { closeTicket, dialog } = await openDialogFor(
      ticket('t-1', 'EB-602', { linkedToGuest: true }),
    );

    expect(within(dialog).getByRole('checkbox', { name: DAMAGE })).not.toBeChecked();
    await click(within(dialog).getByRole('button', { name: 'Confirm close' }));

    expect(closeTicket).toHaveBeenCalledWith('t-1', undefined);
  });

  it('sends the damage attributed to the guest', async () => {
    const { closeTicket, dialog } = await openDialogFor(
      ticket('t-1', 'EB-602', { linkedToGuest: true }),
    );

    await click(within(dialog).getByRole('checkbox', { name: DAMAGE }));
    await click(within(dialog).getByRole('button', { name: 'Confirm close' }));

    expect(closeTicket).toHaveBeenCalledWith('t-1', undefined, true);
  });

  it('explains when the deposit was already settled and clears the damage tick', async () => {
    const open = ticket('t-1', 'EB-602', { linkedToGuest: true });
    const closeTicket = vi.fn(async () => {
      throw new ProblemError(
        409,
        'Deposit already settled',
        'The deposit is already settled and cannot be withheld for damage.',
        [],
      );
    });
    const backend = demoWith({ myTickets: async () => [open], closeTicket });
    await renderApp({ path: '/maintenance', user: 'technician', backend });
    await click(await closeButtonFor('EB-602'));
    const dialog = await screen.findByRole('dialog', { name: 'Close ticket for EB-602?' });

    await click(within(dialog).getByRole('checkbox', { name: DAMAGE }));
    await click(within(dialog).getByRole('button', { name: 'Confirm close' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      "The guest's deposit was already settled; close without attributing the damage.",
    );
    await click(await closeButtonFor('EB-602'));
    const again = await screen.findByRole('dialog', { name: 'Close ticket for EB-602?' });
    expect(within(again).getByRole('checkbox', { name: DAMAGE })).not.toBeChecked();
  });
});

describe('closing a ticket (operator and admin)', () => {
  it.each(['operator', 'admin'] as const)('offers no close to the %s', async (user) => {
    const backend = demoWith({ tickets: async () => [ticket('t-1', 'EB-602')] });
    await renderApp({ path: '/maintenance', user, backend });

    await screen.findByText('EB-602');
    expect(screen.queryByRole('button', { name: /^Close ticket for/ })).not.toBeInTheDocument();
  });
});
