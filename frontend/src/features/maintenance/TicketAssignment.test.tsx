import { act, fireEvent, screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { ProblemError } from '../../backend/problem';
import type { Technician, Ticket } from '../../backend/types';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import { renderApp } from '../../testing/renderApp';

// Giving a ticket to a technician (RIA-93): operators and admins pick one per ticket from the
// technicians the platform lists, and a technician sees the open tickets assigned to them.

requirement('RIA-93');

const HOUR = 3_600_000;

const BRUNO: Technician = { id: '3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b', name: 'Bruno Costa' };
const CARLA: Technician = { id: '8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d', name: 'Carla Dias' };

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

function ticket(id: string, code: string, dueInHours: number, extra: Partial<Ticket> = {}): Ticket {
  return {
    id,
    vehicleCode: code,
    status: 'OPEN',
    description: `Fault on ${code}`,
    openedAt: new Date(Date.now() - HOUR).toISOString(),
    slaDueAt: new Date(Date.now() + dueInHours * HOUR).toISOString(),
    vehicleStatus: 'MAINTENANCE',
    maintenancePending: false,
    outOfSla: false,
    ...extra,
  };
}

function demoWith(overrides: Partial<Backend>): Backend {
  return { ...createDemoBackend({ latencyMs: 0 }), ...overrides };
}

async function technicianFor(code: string) {
  return screen.findByRole('combobox', { name: `Technician for ${code}` });
}

async function choose(select: HTMLElement, technician: Technician) {
  await act(async () => {
    fireEvent.change(select, { target: { value: technician.id } });
  });
}

describe('assigning a ticket (operator and admin)', () => {
  it('offers the listed technicians for each ticket, with the ticket unassigned at first', async () => {
    const backend = demoWith({
      tickets: async () => [ticket('t-1', 'EB-602', 3)],
      technicians: async () => [BRUNO, CARLA],
    });
    await renderApp({ path: '/maintenance', user: 'operator', backend });

    const select = await technicianFor('EB-602');
    await within(select).findByRole('option', { name: 'Bruno Costa' });
    expect(
      within(select)
        .getAllByRole('option')
        .map((option) => option.textContent),
    ).toEqual(['Unassigned', 'Bruno Costa', 'Carla Dias']);
    expect(select).toHaveValue('');
  });

  it('assigns the ticket to the chosen technician and says so', async () => {
    const assignTicket = vi.fn(async (ticketId: string, technicianId: string) =>
      ticket(ticketId, 'EB-602', 3, { technicianId, assignedAt: new Date().toISOString() }),
    );
    const backend = demoWith({
      tickets: async () => [ticket('t-1', 'EB-602', 3)],
      technicians: async () => [BRUNO, CARLA],
      assignTicket,
    });
    await renderApp({ path: '/maintenance', user: 'operator', backend });

    const select = await technicianFor('EB-602');
    await within(select).findByRole('option', { name: 'Carla Dias' });
    await choose(select, CARLA);

    expect(assignTicket).toHaveBeenCalledWith('t-1', CARLA.id);
    expect(await screen.findByRole('status')).toHaveTextContent('EB-602 assigned to Carla Dias.');
  });

  it('shows the technician a ticket is already assigned to', async () => {
    const backend = demoWith({
      tickets: async () => [
        ticket('t-1', 'EB-602', 3, { technicianId: BRUNO.id, assignedAt: '2026-11-30T08:30:00Z' }),
      ],
      technicians: async () => [BRUNO, CARLA],
    });
    await renderApp({ path: '/maintenance', user: 'admin', backend });

    const select = await technicianFor('EB-602');
    await within(select).findByRole('option', { name: 'Bruno Costa' });
    expect(select).toHaveValue(BRUNO.id);
  });

  it.each([
    [422, 'That person is no longer a technician. Pick another one.'],
    [409, 'This ticket is closed, so it cannot be assigned.'],
    [404, 'This ticket no longer exists.'],
    [503, 'The ticket could not be assigned right now. Try again in a moment.'],
    [401, 'Your session has ended. Log in again to assign the ticket.'],
    [403, 'Your account cannot assign tickets.'],
    [500, 'The ticket could not be assigned. Try again.'],
  ])(
    'explains a refused assignment (%i) and keeps the previous choice',
    async (status, message) => {
      const backend = demoWith({
        tickets: async () => [ticket('t-1', 'EB-602', 3)],
        technicians: async () => [BRUNO],
        assignTicket: async () => {
          throw new ProblemError(status, 'Refused', null, []);
        },
      });
      await renderApp({ path: '/maintenance', user: 'operator', backend });

      const select = await technicianFor('EB-602');
      await within(select).findByRole('option', { name: 'Bruno Costa' });
      await choose(select, BRUNO);

      expect(await screen.findByRole('alert')).toHaveTextContent(message);
      expect(select).toHaveValue('');
    },
  );

  it('says why no technician can be picked when the list cannot be read', async () => {
    const backend = demoWith({
      tickets: async () => [ticket('t-1', 'EB-602', 3)],
      technicians: async () => {
        throw new ProblemError(503, 'Technicians unavailable', null, []);
      },
    });
    await renderApp({ path: '/maintenance', user: 'operator', backend });

    expect(
      await screen.findByText(
        'The technicians cannot be listed right now, so tickets cannot be assigned.',
      ),
    ).toBeInTheDocument();
    expect(await technicianFor('EB-602')).toBeDisabled();
  });
});

describe('the picker follows the platform (review of #107)', () => {
  // The assigned technician may no longer be listed: disabled, role removed, or the role given in
  // a way Keycloak cannot list (a composite role or a subgroup).
  it('shows that a ticket is assigned to someone the list does not show', async () => {
    const backend = demoWith({
      tickets: async () => [
        ticket('t-1', 'EB-602', 3, { technicianId: 'gone-1', assignedAt: '2026-11-30T08:30:00Z' }),
      ],
      technicians: async () => [BRUNO, CARLA],
    });
    await renderApp({ path: '/maintenance', user: 'operator', backend });

    const select = await technicianFor('EB-602');
    await within(select).findByRole('option', { name: 'Bruno Costa' });
    expect(select).toHaveValue('gone-1');
    expect(
      within(select).getByRole('option', { name: 'Assigned to someone not listed' }),
    ).toBeDisabled();
  });

  // The ticket the platform returns is what the picker shows, not a copy kept by the page, so the
  // list stays right when it refreshes with another operator's change.
  it('shows the assignment the platform returns', async () => {
    let stored = ticket('t-1', 'EB-602', 3);
    const backend = demoWith({
      tickets: async () => [stored],
      technicians: async () => [BRUNO, CARLA],
      assignTicket: async (_ticketId: string, technicianId: string) => {
        stored = { ...stored, technicianId, assignedAt: new Date().toISOString() };
        return stored;
      },
    });
    await renderApp({ path: '/maintenance', user: 'operator', backend });

    const select = await technicianFor('EB-602');
    await within(select).findByRole('option', { name: 'Carla Dias' });
    await choose(select, CARLA);

    await screen.findByRole('status');
    expect(select).toHaveValue(CARLA.id);
  });
});

describe("a technician's own tickets", () => {
  it('lists the open tickets assigned to the technician, without the assignment control', async () => {
    const myTickets = vi.fn(async () => [
      ticket('t-1', 'EB-233', 20, { technicianId: 'technician' }),
      ticket('t-2', 'EB-602', 3, { technicianId: 'technician' }),
    ]);
    const tickets = vi.fn(async () => [ticket('t-9', 'EB-999', 1)]);
    const backend = demoWith({ myTickets, tickets });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    const panel = await screen.findByRole('region', { name: 'My open tickets' });
    await within(panel).findByText('EB-602');
    expect(
      within(panel)
        .getAllByRole('listitem')
        .map((item) => item.querySelector('.ticket-code')?.textContent),
    ).toEqual(['EB-602', 'EB-233']);
    expect(screen.queryByRole('combobox', { name: /^Technician for/ })).not.toBeInTheDocument();
    expect(screen.queryByText('EB-999')).not.toBeInTheDocument();
    expect(tickets).not.toHaveBeenCalled();
  });

  it('says so when no ticket is assigned to the technician', async () => {
    const backend = demoWith({ myTickets: async () => [] });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    expect(await screen.findByText('No tickets assigned to you')).toBeInTheDocument();
  });
});
