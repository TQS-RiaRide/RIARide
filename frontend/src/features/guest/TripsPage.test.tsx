import { fireEvent, screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { ProblemError } from '../../backend/problem';
import type { PassRecord, Trip } from '../../backend/types';
import i18n from '../../i18n';
import { renderApp } from '../../testing/renderApp';
import { requirement } from '../../test/xray';
import { CHARGES_PAGE_SIZE, TRIPS_PAGE_SIZE } from './TripsPage';

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

function section(name: string): HTMLElement {
  return screen.getByRole('region', { name });
}

describe('TripsPage', () => {
  it('lists past trips newest first, with where they ended and how long they took', async () => {
    await renderApp({ path: '/guest/trips', user: 'guest' });

    expect(screen.getByRole('heading', { level: 1, name: 'Your trips' })).toBeInTheDocument();
    const links = await within(section('Trips')).findAllByRole('link');
    expect(links).toHaveLength(2);
    expect(links[0]).toHaveTextContent('EB-520 → Marés Praia');
    // A screen reader reads a bare clock as a number, so the duration carries its units.
    expect(links[0]).toHaveTextContent('1h 24m');
    expect(links[0]).not.toHaveTextContent('1:24:00');
    expect(links[0]).toHaveAttribute('href', '/guest/trips/trip-past-2');
    expect(links[1]).toHaveTextContent('EB-405 → Centro Histórico');
    expect(links[1]).not.toHaveTextContent('Ended');
  });

  it('shows a running trip without an end hub or a duration', async () => {
    const backend = createDemoBackend({ latencyMs: 0 });
    await backend.buyPass('STAY', 'pm_card_visa', 'key-1');
    await backend.startTrip('EB-101');
    await renderApp({ path: '/guest/trips', user: 'guest', backend });

    const links = await within(section('Trips')).findAllByRole('link');

    expect(links).toHaveLength(3);
    expect(links[0]).toHaveTextContent('EB-101');
    expect(links[0]).not.toHaveTextContent('→');
    expect(links[0]).toHaveTextContent('Unlocking');
    expect(links[0]).toHaveTextContent('—');
  });

  it('names no hub when the end hub is not known', async () => {
    const trip: Trip = {
      id: 'trip-x',
      status: 'ENDED',
      vehicleCode: 'EB-777',
      requestedAt: '2026-11-20T10:00:00Z',
      startedAt: '2026-11-20T10:00:00Z',
      endedAt: '2026-11-20T10:30:00Z',
      endHubId: 'h-gone',
    };
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      myTrips: () => Promise.resolve([trip]),
    };
    await renderApp({ path: '/guest/trips', user: 'guest', backend });

    expect(await within(section('Trips')).findByRole('link')).toHaveTextContent('EB-777 → a hub');
  });

  it('says when the guest has no trips and no charges', async () => {
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      myTrips: () => Promise.resolve([]),
    };
    await renderApp({ path: '/guest/trips', user: 'guest', backend });

    expect(await screen.findByText('No trips yet')).toBeInTheDocument();
    expect(screen.getByText('No charges')).toBeInTheDocument();
  });

  // BR5: the deposit is charged with the pass and refunded at the end.
  it('lists the pass price and the deposit held as charges', async () => {
    const backend = createDemoBackend({ latencyMs: 0 });
    await backend.buyPass('ONE_DAY', 'pm_card_visa', 'key-1');
    await renderApp({ path: '/guest/trips', user: 'guest', backend });

    const charges = section('Charges');

    expect(await within(charges).findByText('1-day pass')).toBeInTheDocument();
    expect(within(charges).getByText('€10.00')).toBeInTheDocument();
    expect(within(charges).getByText('Deposit, refunded at the end')).toBeInTheDocument();
    expect(within(charges).getByText('Held')).toBeInTheDocument();
    expect(within(charges).getByText('€50.00')).toBeInTheDocument();
  });

  // RIA-118: the acceptance criterion. Two trips, one with 2 blocks of overtime (BR7).
  it('shows both trips and the overtime amount, in the trip and in the charges', async () => {
    const backend = createDemoBackend({ latencyMs: 0 });
    await backend.buyPass('STAY', 'pm_card_visa', 'key-1');
    const withTrips: Backend = {
      ...backend,
      myTrips: () => Promise.resolve([shortTrip, longTrip('CHARGED')]),
    };
    await renderApp({ path: '/guest/trips', user: 'guest', backend: withTrips });

    const links = await within(section('Trips')).findAllByRole('link');
    expect(links).toHaveLength(2);
    expect(links[0]).toHaveTextContent('EB-302');
    expect(links[0]).toHaveTextContent('Overtime €4.00');
    expect(links[1]).toHaveTextContent('EB-301');
    expect(links[1]).not.toHaveTextContent('Overtime');
    const charges = section('Charges');
    expect(within(charges).getByText('Overtime, bike EB-302')).toBeInTheDocument();
    expect(within(charges).getByText(/Charged · 2 blocks of 15 minutes$/)).toBeInTheDocument();
    expect(within(charges).getByText('€4.00')).toBeInTheDocument();
    expect(within(charges).getByText('Stay pass')).toBeInTheDocument();
  });

  // The pass closes at the end of the stay; what was charged for overtime is still shown.
  it('lists the overtime as a charge when the guest no longer holds a pass', async () => {
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      myTrips: () => Promise.resolve([longTrip('CHARGED')]),
    };
    await renderApp({ path: '/guest/trips', user: 'guest', backend });

    const charges = section('Charges');
    expect(await within(charges).findByText('Overtime, bike EB-302')).toBeInTheDocument();
    expect(within(charges).getByText('€4.00')).toBeInTheDocument();
    expect(within(charges).queryByText('No charges')).not.toBeInTheDocument();
  });

  it.each([
    ['PENDING', /Being charged · 2 blocks of 15 minutes$/],
    ['UNPAID', /Could not be charged to your card · 2 blocks of 15 minutes$/],
  ] as const)('says when overtime is %s', async (status, label) => {
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      myTrips: () => Promise.resolve([longTrip(status)]),
    };
    await renderApp({ path: '/guest/trips', user: 'guest', backend });

    expect(await within(section('Charges')).findByText(label)).toBeInTheDocument();
  });

  it('shows the overtime in Portuguese', async () => {
    await i18n.changeLanguage('pt');
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      myTrips: () => Promise.resolve([longTrip('CHARGED')]),
    };
    await renderApp({ path: '/guest/trips', user: 'guest', backend });

    expect(
      await within(section('Pagamentos')).findByText('Tempo extra, bicicleta EB-302'),
    ).toBeInTheDocument();
    expect(within(section('Viagens')).getByRole('link')).toHaveTextContent('Tempo extra 4,00 €');
  });

  it('opens a trip from the history', async () => {
    await renderApp({ path: '/guest/trips', user: 'guest' });

    fireEvent.click((await within(section('Trips')).findAllByRole('link'))[1]);

    expect(await screen.findByText(/^Returned at Centro Histórico at/)).toBeInTheDocument();
  });
});

// RIA-118: a 40-minute trip with no overtime, and a 3 h 20 min trip with 2 blocks (BR7).
const shortTrip: Trip = {
  id: 'trip-short',
  status: 'ENDED',
  vehicleCode: 'EB-301',
  requestedAt: '2026-11-30T09:00:00Z',
  startedAt: '2026-11-30T09:00:00Z',
  endedAt: '2026-11-30T09:40:00Z',
  endHubId: 'h-praia',
  overtimeStartsAt: '2026-11-30T12:00:00Z',
  overtime: { blocks: 0, amountCents: 0, status: 'NONE' },
};

function longTrip(status: 'CHARGED' | 'PENDING' | 'UNPAID'): Trip {
  return {
    id: 'trip-long',
    status: 'ENDED',
    vehicleCode: 'EB-302',
    requestedAt: '2026-11-30T10:00:00Z',
    startedAt: '2026-11-30T10:00:00Z',
    endedAt: '2026-11-30T13:20:00Z',
    endHubId: 'h-praia',
    overtimeStartsAt: '2026-11-30T13:00:00Z',
    overtime: { blocks: 2, amountCents: 400, status },
  };
}

// Synthetic ended trips on fictional bikes EB-601, EB-602, ..., trip n on 1 November plus n hours.
function endedTrips(count: number): Trip[] {
  return Array.from({ length: count }, (_, i) => {
    const start = Date.parse('2026-11-01T08:00:00Z') + i * 3_600_000;
    return {
      id: `trip-${i + 1}`,
      status: 'ENDED',
      vehicleCode: `EB-${601 + i}`,
      requestedAt: new Date(start).toISOString(),
      startedAt: new Date(start).toISOString(),
      endedAt: new Date(start + 1_800_000).toISOString(),
      endHubId: 'h-praia',
    };
  });
}

async function renderWithTrips(count: number): Promise<HTMLElement> {
  const backend: Backend = {
    ...createDemoBackend({ latencyMs: 0 }),
    myTrips: () => Promise.resolve(endedTrips(count)),
  };
  await renderApp({ path: '/guest/trips', user: 'guest', backend });
  const trips = section('Trips');
  await within(trips).findAllByRole('link');
  return trips;
}

function shownCodes(trips: HTMLElement): string[] {
  return within(trips)
    .getAllByRole('link')
    .map((link) => /EB-\d+/.exec(link.textContent ?? '')?.[0] ?? '');
}

describe('TripsPage pagination', () => {
  it('shows the newest trips on the first page with the range', async () => {
    const trips = await renderWithTrips(18);

    expect(TRIPS_PAGE_SIZE).toBe(8);
    expect(shownCodes(trips)).toEqual([
      'EB-618',
      'EB-617',
      'EB-616',
      'EB-615',
      'EB-614',
      'EB-613',
      'EB-612',
      'EB-611',
    ]);
    const nav = within(trips).getByRole('navigation', { name: 'Trips, pages' });
    expect(nav).toHaveTextContent('1–8 of 18');
    expect(within(nav).getByRole('button', { name: 'Page 1' })).toHaveAttribute(
      'aria-current',
      'page',
    );
    expect(within(nav).getByRole('button', { name: 'Page 3' })).toBeInTheDocument();
    expect(within(nav).getByRole('button', { name: 'Previous page' })).toBeDisabled();
  });

  it('moves to the next page of older trips', async () => {
    const trips = await renderWithTrips(18);
    const nav = within(trips).getByRole('navigation', { name: 'Trips, pages' });

    fireEvent.click(within(nav).getByRole('button', { name: 'Next page' }));

    expect(shownCodes(trips)).toEqual([
      'EB-610',
      'EB-609',
      'EB-608',
      'EB-607',
      'EB-606',
      'EB-605',
      'EB-604',
      'EB-603',
    ]);
    expect(nav).toHaveTextContent('9–16 of 18');
    expect(within(nav).getByRole('button', { name: 'Page 2' })).toHaveAttribute(
      'aria-current',
      'page',
    );
  });

  it('shows the oldest trips on the last page', async () => {
    const trips = await renderWithTrips(18);
    const nav = within(trips).getByRole('navigation', { name: 'Trips, pages' });

    fireEvent.click(within(nav).getByRole('button', { name: 'Page 3' }));

    expect(shownCodes(trips)).toEqual(['EB-602', 'EB-601']);
    expect(nav).toHaveTextContent('17–18 of 18');
    expect(within(nav).getByRole('button', { name: 'Next page' })).toBeDisabled();
  });

  it('draws no pagination when the trips fit on one page', async () => {
    const trips = await renderWithTrips(TRIPS_PAGE_SIZE);

    expect(shownCodes(trips)).toHaveLength(TRIPS_PAGE_SIZE);
    expect(within(trips).queryByRole('navigation')).not.toBeInTheDocument();
  });
});

// A pass whose time ran out on 29 November, with its deposit refunded in full (BR5).
function closedPass(overrides: Partial<PassRecord> = {}): PassRecord {
  return {
    id: 'pass-closed',
    passType: 'ONE_DAY',
    status: 'CLOSED',
    priceCents: 1000,
    depositCents: 5000,
    currency: 'EUR',
    activatedAt: '2026-11-28T15:00:00Z',
    expiresAt: '2026-11-29T15:00:00Z',
    depositStatus: 'REFUNDED',
    depositRefundedCents: 5000,
    ...overrides,
  };
}

async function renderWithPasses(passes: PassRecord[]): Promise<HTMLElement> {
  const backend: Backend = {
    ...createDemoBackend({ latencyMs: 0 }),
    myTrips: () => Promise.resolve([]),
    myPasses: () => Promise.resolve(passes),
  };
  await renderApp({ path: '/guest/trips', user: 'guest', backend });
  return section(i18n.language === 'pt' ? 'Pagamentos' : 'Charges');
}

// Bug RIA-1140: a pass that closed stays in the guest's history.
describe('TripsPage closed passes', () => {
  requirement('RIA-118');

  it('keeps the price and the refunded deposit of a pass that ended', async () => {
    const charges = await renderWithPasses([closedPass()]);

    expect(await within(charges).findByText('1-day pass')).toBeInTheDocument();
    expect(within(charges).getByText(/^Pass ended/)).toBeInTheDocument();
    expect(within(charges).getByText('€10.00')).toBeInTheDocument();
    expect(within(charges).getByText('Deposit')).toBeInTheDocument();
    expect(within(charges).getByText('Refunded €50.00')).toBeInTheDocument();
    expect(within(charges).getByText('€50.00')).toBeInTheDocument();
    expect(within(charges).queryByText('No charges')).not.toBeInTheDocument();
  });

  // BR5: unpaid overtime is taken from the deposit and the rest is refunded.
  it('says how much of the deposit was refunded', async () => {
    const charges = await renderWithPasses([closedPass({ depositRefundedCents: 4600 })]);

    expect(await within(charges).findByText('Refunded €46.00')).toBeInTheDocument();
    expect(within(charges).getByText('€50.00')).toBeInTheDocument();
  });

  it.each([
    ['HELD', 'Held'],
    ['WITHHELD', 'Withheld. Ask the front desk for the reason.'],
    ['REFUND_FAILED', 'Refund failed'],
  ] as const)('says when the deposit of an ended pass is %s', async (depositStatus, label) => {
    const charges = await renderWithPasses([
      closedPass({ depositStatus, depositRefundedCents: undefined }),
    ]);

    expect(await within(charges).findByText(label)).toBeInTheDocument();
  });

  it('lists every pass of the guest', async () => {
    const charges = await renderWithPasses([
      closedPass({
        id: 'pass-open',
        passType: 'STAY',
        status: 'INACTIVE',
        priceCents: 2500,
        expiresAt: undefined,
        depositStatus: 'HELD',
        depositRefundedCents: undefined,
      }),
      closedPass(),
    ]);

    expect(await within(charges).findByText('Stay pass')).toBeInTheDocument();
    expect(within(charges).getByText('1-day pass')).toBeInTheDocument();
    expect(within(charges).getByText('€25.00')).toBeInTheDocument();
    expect(within(charges).getByText('€10.00')).toBeInTheDocument();
    expect(within(charges).getByText('Held')).toBeInTheDocument();
    expect(within(charges).getByText('Refunded €50.00')).toBeInTheDocument();
  });

  it('shows an ended pass and its deposit in Portuguese', async () => {
    await i18n.changeLanguage('pt');

    const charges = await renderWithPasses([closedPass({ depositRefundedCents: 4600 })]);

    expect(await within(charges).findByText('Passe 1 dia')).toBeInTheDocument();
    expect(within(charges).getByText(/^Passe terminado/)).toBeInTheDocument();
    expect(within(charges).getByText('Caução')).toBeInTheDocument();
    expect(within(charges).getByText('Devolvida 46,00 €')).toBeInTheDocument();
  });

  it('says the charges could not be loaded, not that there are none', async () => {
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      myTrips: () => Promise.resolve([]),
      myPasses: () => Promise.reject(new ProblemError(503, 'Unavailable', '', [])),
    };
    await renderApp({ path: '/guest/trips', user: 'guest', backend });

    // The query is retried once, a second later (App.tsx), before it fails.
    expect(
      await within(section('Charges')).findByRole('alert', {}, { timeout: 4000 }),
    ).toHaveTextContent('We could not load your charges.');
    expect(within(section('Charges')).queryByText('No charges')).not.toBeInTheDocument();
  });
});

function manyPasses(count: number): PassRecord[] {
  return Array.from({ length: count }, (_, i) => {
    const n = String(i + 1).padStart(2, '0');
    return {
      id: `pass-${n}`,
      passType: 'ONE_DAY',
      status: 'CLOSED',
      priceCents: 1000 + i * 100,
      depositCents: 5000,
      depositStatus: 'REFUNDED',
      depositRefundedCents: 5000,
      currency: 'EUR',
      purchasedAt: `2026-11-${n}T10:00:00Z`,
      activatedAt: `2026-11-${n}T10:00:00Z`,
      expiresAt: `2026-11-${n}T23:59:59Z`,
      closedAt: `2026-11-${n}T23:59:59Z`,
    };
  });
}

describe('TripsPage charges pagination', () => {
  it('pages charges and moves to the next page', async () => {
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      myTrips: () => Promise.resolve([]),
      myPasses: () => Promise.resolve(manyPasses(8)),
    };
    await renderApp({ path: '/guest/trips', user: 'guest', backend });
    const charges = section('Charges');

    expect(CHARGES_PAGE_SIZE).toBe(6);
    expect(await within(charges).findByText('€10.00')).toBeInTheDocument();
    expect(within(charges).getByText('€15.00')).toBeInTheDocument();
    expect(within(charges).queryByText('€16.00')).not.toBeInTheDocument();

    const nav = within(charges).getByRole('navigation', { name: 'Charges, pages' });
    expect(nav).toHaveTextContent('1–6 of 8');

    fireEvent.click(within(nav).getByRole('button', { name: 'Next page' }));

    expect(within(charges).getByText('€16.00')).toBeInTheDocument();
    expect(within(charges).getByText('€17.00')).toBeInTheDocument();
    expect(within(charges).queryByText('€10.00')).not.toBeInTheDocument();
    expect(nav).toHaveTextContent('7–8 of 8');
  });

  it('draws no pagination when charges fit on one page', async () => {
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      myTrips: () => Promise.resolve([]),
      myPasses: () => Promise.resolve(manyPasses(CHARGES_PAGE_SIZE)),
    };
    await renderApp({ path: '/guest/trips', user: 'guest', backend });
    const charges = section('Charges');

    expect(await within(charges).findByText('€10.00')).toBeInTheDocument();
    expect(within(charges).queryByRole('navigation')).not.toBeInTheDocument();
  });
});
