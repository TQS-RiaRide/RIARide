import { act, fireEvent, screen, within } from '@testing-library/react';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { ProblemError } from '../../backend/problem';
import type { Ticket } from '../../backend/types';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import { renderApp } from '../../testing/renderApp';

// Recording a battery swap (RIA-3822): a technician sees the battery badge and "Record battery
// swap" / "Registar troca" button only on battery tickets, confirms in a dialog (with optional
// note), and sees the confirmation and closed ticket badge.

requirement('RIA-3822');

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
    description: `Battery drained on ${code}`,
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

function demoWith(overrides: Partial<Backend>): Backend {
  return { ...createDemoBackend({ latencyMs: 0 }), ...overrides };
}

async function click(element: HTMLElement) {
  await act(async () => {
    fireEvent.click(element);
  });
}

describe('recording a battery swap (technician)', () => {
  it('shows the swap button and badge only on battery tickets', async () => {
    const backend = demoWith({
      myTickets: async () => [
        ticket('t-bat', 'EB-951', { faultCode: 'BATTERY' }),
        ticket('t-gen', 'EB-952', { description: 'Flat tyre' }),
      ],
    });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    expect(
      await screen.findByRole('button', { name: 'Record battery swap for EB-951' }),
    ).toBeEnabled();
    expect(
      screen.queryByRole('button', { name: 'Record battery swap for EB-952' }),
    ).not.toBeInTheDocument();
  });

  it('confirms the swap with an optional note and removes the ticket from the open list', async () => {
    const open = ticket('t-bat', 'EB-951', { faultCode: 'BATTERY' });
    let mine = [open];
    const swapBattery = vi.fn(async (ticketId: string, note?: string) => {
      mine = [];
      return {
        ...open,
        id: ticketId,
        status: 'CLOSED',
        vehicleStatus: 'AVAILABLE' as const,
        resolvedAt: new Date().toISOString(),
        batterySwapped: true,
        ...(note ? { resolutionNote: note } : {}),
      };
    });
    const backend = demoWith({ myTickets: async () => mine, swapBattery });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    await click(await screen.findByRole('button', { name: 'Record battery swap for EB-951' }));
    const dialog = await screen.findByRole('dialog', {
      name: 'Record battery swap for EB-951?',
    });
    fireEvent.change(within(dialog).getByLabelText('Resolution note (optional)'), {
      target: { value: '  Installed pack #12  ' },
    });
    await click(within(dialog).getByRole('button', { name: 'Confirm swap' }));

    expect(swapBattery).toHaveBeenCalledWith('t-bat', 'Installed pack #12');
    expect(await screen.findByRole('status')).toHaveTextContent(
      'Battery swapped for EB-951 (100 %). Ticket closed. The bike is available again.',
    );
    const panel = await screen.findByRole('region', { name: 'My open tickets' });
    expect(within(panel).queryByText('EB-951')).not.toBeInTheDocument();
  });

  it('sends nothing when the technician cancels the dialog', async () => {
    const swapBattery = vi.fn();
    const backend = demoWith({
      myTickets: async () => [ticket('t-bat', 'EB-951', { faultCode: 'BATTERY' })],
      swapBattery,
    });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    await click(await screen.findByRole('button', { name: 'Record battery swap for EB-951' }));
    const dialog = await screen.findByRole('dialog', {
      name: 'Record battery swap for EB-951?',
    });
    await click(within(dialog).getByRole('button', { name: 'Cancel' }));

    expect(swapBattery).not.toHaveBeenCalled();
  });

  it('shows the Portuguese button label "Registar troca" and Portuguese dialog', async () => {
    await i18n.changeLanguage('pt');
    const backend = demoWith({
      myTickets: async () => [ticket('t-bat', 'EB-951', { faultCode: 'BATTERY' })],
    });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    const button = await screen.findByRole('button', {
      name: 'Registar troca de bateria de EB-951',
    });
    expect(button).toHaveTextContent('Registar troca');
    await click(button);
    expect(
      await screen.findByRole('dialog', { name: 'Registar troca de bateria de EB-951?' }),
    ).toBeInTheDocument();
  });

  it('shows an error alert when the swap is refused', async () => {
    const swapBattery = vi.fn(async () => {
      throw new ProblemError(409, 'Battery swap refused', 'Already closed', []);
    });
    const backend = demoWith({
      myTickets: async () => [ticket('t-bat', 'EB-951', { faultCode: 'BATTERY' })],
      swapBattery,
    });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    await click(await screen.findByRole('button', { name: 'Record battery swap for EB-951' }));
    const dialog = await screen.findByRole('dialog', {
      name: 'Record battery swap for EB-951?',
    });
    await click(within(dialog).getByRole('button', { name: 'Confirm swap' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'A battery swap cannot be recorded on this ticket.',
    );
  });

  it('shows the battery swapped badge in closed tickets history', async () => {
    const backend = demoWith({
      myTickets: async () => [],
      myClosedTickets: async () => [
        ticket('t-bat', 'EB-951', {
          status: 'CLOSED',
          faultCode: 'BATTERY',
          batterySwapped: true,
          resolvedAt: new Date().toISOString(),
          resolutionNote: 'Fresh pack',
        }),
      ],
    });
    await renderApp({ path: '/maintenance', user: 'technician', backend });

    await click(await screen.findByRole('button', { name: 'Show closed tickets' }));
    const history = await screen.findByRole('region', { name: 'Closed tickets' });
    expect(await within(history).findByText('Battery swapped (100 %)')).toBeInTheDocument();
  });
});

describe('opening a battery ticket (operator)', () => {
  it('sends faultCode BATTERY when the operator checks the battery ticket box', async () => {
    const openTicket = vi.fn(async (req) => ({
      ...ticket('t-new', req.vehicleCode, {
        description: req.description,
        faultCode: req.faultCode,
      }),
    }));
    const backend = demoWith({ openTicket });
    await renderApp({ path: '/maintenance', user: 'operator', backend });

    fireEvent.change(await screen.findByLabelText('Bike code'), { target: { value: 'EB-951' } });
    fireEvent.change(screen.getByLabelText('Fault'), { target: { value: 'Battery at 12 %' } });
    fireEvent.click(screen.getByLabelText('Battery ticket (requires battery swap)'));
    await click(screen.getByRole('button', { name: 'Open ticket' }));

    expect(openTicket).toHaveBeenCalledWith({
      vehicleCode: 'EB-951',
      description: 'Battery at 12 %',
      faultCode: 'BATTERY',
    });
  });
});
