import { act, fireEvent, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { ProblemError } from '../../backend/problem';
import type { Trip } from '../../backend/types';
import i18n from '../../i18n';
import { renderApp } from '../../testing/renderApp';

const HOUR_MS = 3_600_000;

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

function tripReturning(trip: Trip): Backend {
  return { ...createDemoBackend({ latencyMs: 0 }), trip: () => Promise.resolve(trip) };
}

function ridingTrip(startedMsAgo: number): Trip {
  const startedAt = new Date(Date.now() - startedMsAgo).toISOString();
  return {
    id: 'trip-1',
    status: 'IN_USE',
    vehicleCode: 'EB-401',
    requestedAt: startedAt,
    startedAt,
    endedAt: null,
    endHubId: null,
  };
}

describe('TripPage', () => {
  // BR13: the page waits for telemetry to confirm the unlock, then shows the running clock (BR7).
  it('shows the unlock in progress, then the ride once telemetry confirms it', async () => {
    const starting: Trip = { ...ridingTrip(0), status: 'STARTING', startedAt: null };
    let telemetry: Trip = starting;
    await renderApp({
      path: '/guest/trips/trip-1',
      user: 'guest',
      backend: { ...createDemoBackend({ latencyMs: 0 }), trip: () => Promise.resolve(telemetry) },
    });

    expect(await screen.findByRole('heading', { level: 1, name: /Unlocking/ })).toBeInTheDocument();
    expect(screen.getByText('Unlocking…')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'End trip' })).not.toBeInTheDocument();

    act(() => {
      telemetry = ridingTrip(0);
    });

    expect(
      await screen.findByRole('heading', { level: 1, name: /Riding/ }, { timeout: 3000 }),
    ).toBeInTheDocument();
    expect(screen.getByText(/^(3h|2h 59m) left of the 3\s?h included\.$/)).toBeInTheDocument();
    expect(screen.getByLabelText(/^Time on the bike:/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'End trip' })).toBeInTheDocument();
  });

  // BR7: beyond 3 h the extra time is overtime.
  it('shows the overtime of a ride longer than the 3 h included', async () => {
    await renderApp({
      path: '/guest/trips/trip-1',
      user: 'guest',
      backend: tripReturning(ridingTrip(4 * HOUR_MS + 30 * 60_000)),
    });

    expect(
      await screen.findByText('Overtime: 1h 30m, charged every 15 minutes.'),
    ).toBeInTheDocument();
  });

  // RIA-89, BR8: the pass ends 30 min into the ride, so overtime counts from then, not from 3 h.
  it('counts overtime from when the backend says it starts', async () => {
    const riding = ridingTrip(45 * 60_000);
    const startedAt = Date.parse(riding.startedAt ?? '');
    await renderApp({
      path: '/guest/trips/trip-1',
      user: 'guest',
      backend: tripReturning({
        ...riding,
        overtimeStartsAt: new Date(startedAt + 30 * 60_000).toISOString(),
      }),
    });

    expect(await screen.findByText('Overtime: 15m, charged every 15 minutes.')).toBeInTheDocument();
  });

  // RIA-96: the included time is the rule of use in force, here 2 h.
  it('shows the time included until overtime starts', async () => {
    const riding = ridingTrip(HOUR_MS);
    const startedAt = Date.parse(riding.startedAt ?? '');
    await renderApp({
      path: '/guest/trips/trip-1',
      user: 'guest',
      backend: tripReturning({
        ...riding,
        overtimeStartsAt: new Date(startedAt + 2 * HOUR_MS).toISOString(),
      }),
    });

    expect(await screen.findByText(/^(1h|59m) left of the 2\s?h included\.$/)).toBeInTheDocument();
  });

  it.each([
    ['CHARGED', 'Overtime charged: €4.00 for 2 blocks of 15 minutes.'],
    ['PENDING', 'Overtime of €4.00 for 2 blocks of 15 minutes is being charged.'],
    ['UNPAID', 'The overtime of €4.00 could not be charged to your card.'],
  ] as const)(
    "tells the guest how an ended trip's overtime was charged (%s)",
    async (status, text) => {
      const riding = ridingTrip(4 * HOUR_MS);
      const startedAt = Date.parse(riding.startedAt ?? '');
      await renderApp({
        path: '/guest/trips/trip-1',
        user: 'guest',
        backend: tripReturning({
          ...riding,
          status: 'ENDED',
          endedAt: new Date(startedAt + 3 * HOUR_MS + 20 * 60_000).toISOString(),
          overtimeStartsAt: new Date(startedAt + 3 * HOUR_MS).toISOString(),
          overtime: { blocks: 2, amountCents: 400, status },
        }),
      });

      expect(await screen.findByText(text)).toBeInTheDocument();
    },
  );

  // The amount is written in the currency of the guest's pass, as on the trips page.
  it("shows the overtime charge in the currency of the guest's pass", async () => {
    const riding = ridingTrip(4 * HOUR_MS);
    const startedAt = Date.parse(riding.startedAt ?? '');
    const backend: Backend = {
      ...tripReturning({
        ...riding,
        status: 'ENDED',
        endedAt: new Date(startedAt + 3 * HOUR_MS + 20 * 60_000).toISOString(),
        overtimeStartsAt: new Date(startedAt + 3 * HOUR_MS).toISOString(),
        overtime: { blocks: 2, amountCents: 400, status: 'CHARGED' },
      }),
      myPasses: () =>
        Promise.resolve([
          {
            id: 'pass-gbp',
            passType: 'ONE_DAY',
            status: 'ACTIVE',
            priceCents: 1000,
            depositCents: 5000,
            currency: 'GBP',
            depositStatus: 'HELD',
          },
        ]),
    };
    await renderApp({ path: '/guest/trips/trip-1', user: 'guest', backend });

    expect(
      await screen.findByText('Overtime charged: £4.00 for 2 blocks of 15 minutes.'),
    ).toBeInTheDocument();
  });

  it('says nothing about a charge for an ended trip without overtime', async () => {
    const riding = ridingTrip(2 * HOUR_MS);
    const startedAt = Date.parse(riding.startedAt ?? '');
    await renderApp({
      path: '/guest/trips/trip-1',
      user: 'guest',
      backend: tripReturning({
        ...riding,
        status: 'ENDED',
        endedAt: new Date(startedAt + HOUR_MS).toISOString(),
        overtimeStartsAt: new Date(startedAt + 3 * HOUR_MS).toISOString(),
        overtime: { blocks: 0, amountCents: 0, status: 'NONE' },
      }),
    });

    expect(await screen.findByRole('heading', { level: 1, name: /Ended/ })).toBeInTheDocument();
    expect(screen.queryByText(/charged/)).not.toBeInTheDocument();
  });

  it('tells the guest a bike that did not confirm the unlock is still booked for them', async () => {
    const failed: Trip = { ...ridingTrip(0), status: 'FAILED', startedAt: null };
    await renderApp({ path: '/guest/trips/trip-1', user: 'guest', backend: tripReturning(failed) });

    expect(await screen.findByRole('alert')).toHaveTextContent(
      "The bike didn't unlock. Your pass wasn't used; EB-401 is held for you for 15 minutes.",
    );
    expect(screen.getAllByRole('link', { name: 'Back to bikes' })).toHaveLength(1);
  });

  it('shows where and when an ended trip was returned', async () => {
    await renderApp({ path: '/guest/trips/trip-past-1', user: 'guest' });

    expect(await screen.findByRole('heading', { level: 1, name: /Ended/ })).toBeInTheDocument();
    expect(
      await screen.findByText(/^Returned at Centro Histórico at \d{1,2}:\d{2}\s?[AP]M\.$/),
    ).toBeInTheDocument();
    expect(screen.getByText('0:48:00')).toBeInTheDocument();
  });

  it('names no hub when the end hub is unknown', async () => {
    const ended: Trip = {
      ...ridingTrip(HOUR_MS),
      status: 'ENDED',
      endedAt: new Date().toISOString(),
      endHubId: 'h-gone',
    };
    await renderApp({ path: '/guest/trips/trip-1', user: 'guest', backend: tripReturning(ended) });

    expect(await screen.findByText(/^Returned at a hub at/)).toBeInTheDocument();
  });

  it('says the trip could not be found', async () => {
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      trip: () => Promise.reject(new ProblemError(404, 'Trip not found', null, [])),
    };
    await renderApp({ path: '/guest/trips/nope', user: 'guest', backend });

    expect(
      await screen.findByText('We could not find this trip', {}, { timeout: 4000 }),
    ).toBeInTheDocument();
    expect(screen.getByText('It may belong to another account.')).toBeInTheDocument();
  });

  it('opens the sheet to end the ride at a hub', async () => {
    await renderApp({
      path: '/guest/trips/trip-1',
      user: 'guest',
      backend: tripReturning(ridingTrip(10 * 60_000)),
    });

    fireEvent.click(await screen.findByRole('button', { name: 'End trip' }));

    expect(await screen.findByRole('dialog', { name: 'End trip' })).toBeInTheDocument();
  });

  // RIA-4191: an ended trip has no time left to show.
  it('shows no time left on an ended trip', async () => {
    const startedAt = new Date(Date.now() - HOUR_MS).toISOString();
    await renderApp({
      path: '/guest/trips/trip-1',
      user: 'guest',
      backend: tripReturning({
        ...ridingTrip(HOUR_MS),
        status: 'ENDED',
        startedAt,
        endedAt: new Date(Date.now() - 60_000).toISOString(),
        endHubId: 'h-praia',
      }),
    });

    expect(await screen.findByRole('heading', { level: 1, name: /Ended/ })).toBeInTheDocument();
    expect(screen.queryByText(/left of the/)).not.toBeInTheDocument();
  });

  // BR4, RIA-4193: the first trip activates the pass when telemetry confirms the unlock, and the
  // pass card shows it on return to the bikes, not the answer read while the bike was unlocking.
  it('refreshes the pass card once the first trip is under way', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    try {
      vi.setSystemTime(new Date('2026-12-21T12:00:00Z'));
      const demo = createDemoBackend({ latencyMs: 0 });
      await demo.buyPass('STAY', 'pm_card_visa', 'key-1');
      const inactive = await demo.currentPass();
      if (!inactive) throw new Error('No pass');
      let riding = false;
      const starting: Trip = { ...ridingTrip(0), status: 'STARTING', startedAt: null };
      const backend: Backend = {
        ...demo,
        currentPass: () =>
          Promise.resolve(
            riding
              ? {
                  ...inactive,
                  status: 'ACTIVE',
                  expiresAt: new Date(Date.now() + HOUR_MS).toISOString(),
                }
              : inactive,
          ),
        startTrip: () => Promise.resolve(starting),
        trip: () => Promise.resolve(riding ? ridingTrip(0) : starting),
      };
      await renderApp({ path: '/guest', user: 'guest', backend });
      expect(await screen.findByText('Not started')).toBeInTheDocument();

      fireEvent.click(await screen.findByRole('button', { name: 'Unlock EB-101' }));
      expect(await screen.findByRole('heading', { level: 1, name: /Unlocking/ })).toBeInTheDocument();
      riding = true;
      await vi.advanceTimersByTimeAsync(1100);
      expect(
        await screen.findByRole('heading', { level: 1, name: /Riding/ }),
      ).toBeInTheDocument();
      fireEvent.click(screen.getByRole('link', { name: 'Back to bikes' }));

      expect(await screen.findByText('Active')).toBeInTheDocument();
      expect(screen.queryByText('Not started')).not.toBeInTheDocument();
    } finally {
      vi.useRealTimers();
    }
  });
});
