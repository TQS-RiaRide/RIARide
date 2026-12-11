import { fireEvent, screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { ProblemError } from '../../backend/problem';
import type { Stay } from '../../backend/types';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import { renderApp } from '../../testing/renderApp';

// Checking a guest out early and cancelling a stay from the backoffice (RIA-1147). Only the Date
// is faked, so the timers the app uses keep running.

const TODAY = '2026-11-30';

function stay(id: string, guestName: string, checkIn: string, checkOut: string): Stay {
  return {
    id,
    hotelId: 'h-praia',
    guestName,
    stayCode: `CODE${id}`,
    checkIn,
    checkOut,
    status: 'ACTIVE',
  };
}

const STAYING = stay('s-in', 'Rita Almeida', '2026-11-28', '2026-12-02');
const ARRIVING = stay('s-future', 'Lena Fischer', '2026-12-05', '2026-12-08');
const LEAVING = stay('s-leaving', 'Tomás Ferreira', '2026-11-28', TODAY);

async function renderStays(overrides: Partial<Backend> = {}) {
  const demo = createDemoBackend({ latencyMs: 0 });
  let current = [STAYING, ARRIVING, LEAVING];
  const found = (id: string): Stay => {
    const match = current.find((s) => s.id === id);
    if (!match) throw new Error(`No stay ${id}`);
    return match;
  };
  const backend: Backend = {
    ...demo,
    stays: async () => current,
    checkOutStay: vi.fn(async (id: string) => {
      current = current.map((s) => (s.id === id ? { ...s, checkOut: TODAY } : s));
      return found(id);
    }),
    cancelStay: vi.fn(async (id: string) => {
      const cancelled = found(id);
      current = current.filter((s) => s.id !== id);
      return { ...cancelled, status: 'CANCELLED' as const };
    }),
    ...overrides,
  };
  await renderApp({ path: '/hotel', user: 'manager', backend });
  const region = screen.getByRole('region', { name: 'Stays' });
  await within(region).findByText('Rita Almeida');
  return { region, backend };
}

beforeEach(async () => {
  vi.useFakeTimers({ toFake: ['Date'] });
  vi.setSystemTime(new Date(`${TODAY}T10:00:00Z`));
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

describe('stay actions', () => {
  requirement('RIA-1147');

  it('offers check-out for a stay in progress and cancellation for one not started', async () => {
    const { region } = await renderStays();

    expect(
      within(region).getByRole('button', { name: 'Check out early: Rita Almeida' }),
    ).toBeInTheDocument();
    expect(
      within(region).getByRole('button', { name: 'Cancel stay: Lena Fischer' }),
    ).toBeInTheDocument();
    expect(within(region).queryByRole('button', { name: /Tomás Ferreira/ })).toBeNull();
  });

  it('checks a guest out only after the manager confirms', async () => {
    const { region, backend } = await renderStays();

    fireEvent.click(within(region).getByRole('button', { name: 'Check out early: Rita Almeida' }));
    const dialog = await screen.findByRole('dialog', { name: 'Check out Rita Almeida today?' });
    expect(dialog).toHaveTextContent('ends at the end of today');
    expect(backend.checkOutStay).not.toHaveBeenCalled();

    fireEvent.click(within(dialog).getByRole('button', { name: 'Check out' }));

    expect(await screen.findByText('Rita Almeida now checks out today.')).toBeInTheDocument();
    expect(backend.checkOutStay).toHaveBeenCalledWith('s-in');
  });

  it('cancels a stay after the manager confirms, and takes it off the list', async () => {
    const { region, backend } = await renderStays();

    fireEvent.click(within(region).getByRole('button', { name: 'Cancel stay: Lena Fischer' }));
    const dialog = await screen.findByRole('dialog', { name: 'Cancel the stay of Lena Fischer?' });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Cancel stay' }));

    expect(
      await screen.findByText('The stay of Lena Fischer is cancelled. Its code no longer works.'),
    ).toBeInTheDocument();
    expect(backend.cancelStay).toHaveBeenCalledWith('s-future');
    expect(within(region).queryByText('Lena Fischer')).toBeNull();
  });

  it('keeps the stay when the manager backs out', async () => {
    const { region, backend } = await renderStays();

    fireEvent.click(within(region).getByRole('button', { name: 'Cancel stay: Lena Fischer' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Keep stay' }));

    expect(backend.cancelStay).not.toHaveBeenCalled();
  });

  it.each([
    ['Stay has a pass', 'already bought a pass, which cannot be refunded'],
    ['Stay already started', 'The stay changed meanwhile'],
    ['Service unavailable', 'could not be changed. Try again'],
  ])('explains why the stay was not cancelled: %s', async (title, message) => {
    const { region } = await renderStays({
      cancelStay: () => Promise.reject(new ProblemError(409, title, null, [])),
    });

    fireEvent.click(within(region).getByRole('button', { name: 'Cancel stay: Lena Fischer' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Cancel stay' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(message);
  });
});

describe('demo backend: stay changes', () => {
  requirement('RIA-1147');

  it('makes today the check-out of a stay in progress', async () => {
    const demo = createDemoBackend({ latencyMs: 0 });
    const [first] = await demo.stays();

    const changed = await demo.checkOutStay(first.id);

    expect(changed.checkOut).toBe(TODAY);
  });

  it('drops a cancelled stay from the list', async () => {
    const demo = createDemoBackend({ latencyMs: 0 });
    const [first] = await demo.stays();

    const cancelled = await demo.cancelStay(first.id);

    expect(cancelled.status).toBe('CANCELLED');
    expect((await demo.stays()).map((s) => s.id)).not.toContain(first.id);
  });
});
