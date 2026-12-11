import { act, fireEvent, screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { NetworkError } from '../../backend/problem';
import type { Ticket } from '../../backend/types';
import i18n from '../../i18n';
import { formatDateTime } from '../../lib/format';
import { requirement } from '../../test/xray';
import { renderApp } from '../../testing/renderApp';

// RIA-1145: each open ticket says which hub its bike is at, and closed tickets can be listed with
// their close date and resolution note.

requirement('RIA-1145');

const HOUR = 3_600_000;
// A failed load is retried once on its own before the page says it failed.
const AFTER_RETRY = { timeout: 4000 };
const RESOLVED_AT = '2026-11-30T09:15:00Z';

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
    ...extra,
  };
}

function closedTicket(id: string, code: string, extra: Partial<Ticket> = {}): Ticket {
  return ticket(id, code, {
    status: 'CLOSED',
    vehicleStatus: 'AVAILABLE',
    resolvedAt: RESOLVED_AT,
    ...extra,
  });
}

function demoWith(overrides: Partial<Backend>): Backend {
  return { ...createDemoBackend({ latencyMs: 0 }), ...overrides };
}

async function click(element: HTMLElement) {
  await act(async () => {
    fireEvent.click(element);
  });
}

async function showClosedTickets() {
  await click(await screen.findByRole('button', { name: 'Show closed tickets' }));
  return screen.findByRole('region', { name: 'Closed tickets' });
}

describe('where the bike is', () => {
  it.each([
    ['technician', 'myTickets'],
    ['operator', 'tickets'],
  ] as const)('tells the %s the hub of each open ticket’s bike', async (user, method) => {
    const backend = demoWith({
      [method]: async () => [
        ticket('t-1', 'EB-602', { hubName: 'Marés Centro' }),
        ticket('t-2', 'EB-233'),
      ],
    });
    await renderApp({ path: '/maintenance', user, backend });

    const docked = (await screen.findByText('Fault on EB-602')).closest('li');
    const without = screen.getByText('Fault on EB-233').closest('li');
    expect(docked).toHaveTextContent('Hub: Marés Centro');
    expect(without).toHaveTextContent('No hub');
  });

  it('says it in Portuguese', async () => {
    await i18n.changeLanguage('pt');
    const backend = demoWith({ myTickets: async () => [ticket('t-2', 'EB-233')] });

    await renderApp({ path: '/maintenance', user: 'technician', backend });

    expect(await screen.findByText('Sem hub')).toBeInTheDocument();
  });
});

describe('closed tickets', () => {
  it('are read only once they are asked for', async () => {
    const myClosedTickets = vi.fn(async () => []);
    const backend = demoWith({ myClosedTickets });

    await renderApp({ path: '/maintenance', user: 'technician', backend });
    await screen.findByRole('button', { name: 'Show closed tickets' });

    expect(myClosedTickets).not.toHaveBeenCalled();
  });

  it.each([
    ['technician', 'myClosedTickets'],
    ['operator', 'closedTickets'],
    ['admin', 'closedTickets'],
  ] as const)('are listed for the %s with close date and note', async (user, method) => {
    const backend = demoWith({
      [method]: async () => [
        closedTicket('t-1', 'EB-602', { resolutionNote: 'Replaced the chain.' }),
        closedTicket('t-2', 'EB-233'),
      ],
    });
    await renderApp({ path: '/maintenance', user, backend });

    const region = await showClosedTickets();

    const noted = (await within(region).findByText('EB-602')).closest('li');
    const without = within(region).getByText('EB-233').closest('li');
    const closedOn = `Closed ${formatDateTime(RESOLVED_AT, 'en')}`;
    expect(noted).toHaveTextContent(closedOn);
    expect(noted).toHaveTextContent('Replaced the chain.');
    expect(without).toHaveTextContent('No resolution note');
  });

  it('can be hidden again', async () => {
    await renderApp({ path: '/maintenance', user: 'technician' });
    await showClosedTickets();

    const toggle = screen.getByRole('button', { name: 'Hide closed tickets' });
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
    await click(toggle);

    expect(screen.queryByRole('region', { name: 'Closed tickets' })).not.toBeInTheDocument();
  });

  it('say when there are none', async () => {
    const backend = demoWith({ myClosedTickets: async () => [] });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    const region = await showClosedTickets();

    expect(await within(region).findByText('No closed tickets')).toBeInTheDocument();
  });

  it('say when they could not be loaded and offer another try', async () => {
    const myClosedTickets = vi
      .fn<Backend['myClosedTickets']>()
      .mockRejectedValue(new NetworkError());
    const backend = demoWith({ myClosedTickets });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    const region = await showClosedTickets();
    expect(
      await within(region).findByText('We could not load the closed tickets.', {}, AFTER_RETRY),
    ).toBeInTheDocument();
    myClosedTickets.mockResolvedValue([closedTicket('t-1', 'EB-602')]);
    await click(within(region).getByRole('button', { name: 'Try again' }));

    expect(await within(region).findByText('EB-602')).toBeInTheDocument();
  });
});
