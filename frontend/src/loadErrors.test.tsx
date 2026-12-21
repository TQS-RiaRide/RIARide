import { act, fireEvent, screen, within } from '@testing-library/react';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from './backend/Backend';
import { createDemoBackend } from './backend/demoBackend';
import { ProblemError } from './backend/problem';
import { LIVE_REFRESH_MS } from './backend/queries';
import type { Trip } from './backend/types';
import type { PersonaId } from './features/auth/demoAuth';
import i18n from './i18n';
import { IS_MAC } from './lib/hooks';
import { renderApp } from './testing/renderApp';

// RIA-1138: a load that failed says so and offers another try. It never looks like an empty list,
// and a failed background refresh never takes away what the screen already shows.

// The query client tries each failed load once more, one second later.
const AFTER_RETRY = { timeout: 4000 };

beforeAll(() => {
  Element.prototype.scrollIntoView = () => undefined;
});

beforeEach(async () => {
  await i18n.changeLanguage('en');
  vi.stubGlobal(
    'ResizeObserver',
    class {
      observe() {}
      unobserve() {}
      disconnect() {}
    },
  );
});

afterEach(async () => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
  window.localStorage.clear();
  await i18n.changeLanguage('en');
});

const down = () => Promise.reject(new ProblemError(500, 'Server error', null, []));

type Reads =
  | 'accounts'
  | 'currentPass'
  | 'currentReservation'
  | 'fleet'
  | 'fleetDashboard'
  | 'hubs'
  | 'kpis'
  | 'myPasses'
  | 'myTickets'
  | 'myTrips'
  | 'route'
  | 'routes'
  | 'stays'
  | 'techMetrics'
  | 'technicians'
  | 'tickets'
  | 'trip'
  | 'usageRule';

// The demo backend with some reads failing until `recover` is called.
function failing(...reads: Reads[]) {
  const demo = createDemoBackend({ latencyMs: 0 });
  let broken = true;
  const overrides = Object.fromEntries(
    reads.map((read) => [
      read,
      (...args: never[]) =>
        broken ? down() : (demo[read] as (...a: never[]) => Promise<unknown>)(...args),
    ]),
  );
  return {
    backend: { ...demo, ...overrides } as Backend,
    recover: () => {
      broken = false;
    },
  };
}

async function alertSaying(message: string): Promise<HTMLElement> {
  const text = await screen.findByText(message, {}, AFTER_RETRY);
  const alert = text.closest<HTMLElement>('[role="alert"]');
  if (!alert) throw new Error(`"${message}" is not announced as an alert`);
  return alert;
}

async function tryAgain(alert: HTMLElement) {
  await act(async () => {
    fireEvent.click(within(alert).getByRole('button', { name: 'Try again' }));
  });
}

interface ScreenCase {
  name: string;
  path: string;
  user: PersonaId;
  reads: Reads[];
  message: string;
  /** What the screen must not claim while it does not know. */
  never?: string;
}

const SCREENS: ScreenCase[] = [
  {
    name: 'fleet bikes',
    path: '/fleet',
    user: 'operator',
    reads: ['fleet'],
    message: 'We could not load the bikes.',
    never: 'No bikes yet',
  },
  {
    name: 'fleet hubs',
    path: '/fleet',
    user: 'operator',
    reads: ['hubs'],
    message: 'We could not load the hubs.',
    never: 'No hubs yet',
  },
  {
    name: 'fleet tickets',
    path: '/fleet',
    user: 'operator',
    reads: ['fleetDashboard'],
    message: 'We could not load the tickets.',
    never: 'No open tickets',
  },
  {
    name: 'open tickets',
    path: '/maintenance',
    user: 'operator',
    reads: ['tickets'],
    message: 'We could not load the tickets.',
    never: 'No open tickets',
  },
  {
    name: "technician's tickets",
    path: '/maintenance',
    user: 'technician',
    reads: ['myTickets'],
    message: 'We could not load the tickets.',
    never: 'No tickets assigned to you',
  },
  {
    name: 'guest hubs',
    path: '/guest',
    user: 'guest',
    reads: ['hubs'],
    message: 'We could not load the hubs.',
    never: 'No hubs to show yet',
  },
  {
    name: 'guest pass',
    path: '/guest',
    user: 'guest',
    reads: ['currentPass'],
    message: 'We could not load your pass.',
    never: 'No pass yet',
  },
  {
    name: 'guest running trip',
    path: '/guest',
    user: 'guest',
    reads: ['myTrips'],
    message: 'We could not load your trips.',
  },
  {
    name: 'guest booking',
    path: '/guest',
    user: 'guest',
    reads: ['currentReservation'],
    message: 'We could not load your booking.',
  },
  {
    name: 'trip history',
    path: '/guest/trips',
    user: 'guest',
    reads: ['myTrips'],
    message: 'We could not load your trips.',
    never: 'No trips yet',
  },
  {
    name: 'charges',
    path: '/guest/trips',
    user: 'guest',
    reads: ['myPasses'],
    message: 'We could not load your charges.',
    never: 'No charges',
  },
  {
    name: 'stays',
    path: '/hotel',
    user: 'manager',
    reads: ['stays'],
    message: 'We could not load the stays.',
    never: 'No stays yet',
  },
  {
    name: 'service indicators',
    path: '/hotel?tab=kpis',
    user: 'manager',
    reads: ['kpis'],
    message: 'We could not load the indicators.',
    never: 'The indicators are not available yet',
  },
  {
    name: 'technical metrics',
    path: '/hotel?tab=kpis',
    user: 'manager',
    reads: ['techMetrics'],
    message: 'We could not load the technical metrics.',
  },
  {
    name: 'published routes',
    path: '/hotel?tab=routes',
    user: 'manager',
    reads: ['routes'],
    message: 'We could not load the routes.',
    never: 'No routes published yet',
  },
  {
    name: 'rules of use',
    path: '/hotel?tab=settings',
    user: 'manager',
    reads: ['usageRule'],
    message: 'The rules of use could not be loaded. Try again in a moment.',
  },
];

describe('a failed load (RIA-1138)', () => {
  it.each(SCREENS)(
    'says so instead of showing nothing: $name',
    async ({ path, user, reads, message, never }) => {
      const { backend, recover } = failing(...reads);
      await renderApp({ path, user, backend });

      const alert = await alertSaying(message);
      if (never) expect(screen.queryByText(never)).not.toBeInTheDocument();

      recover();
      await tryAgain(alert);

      await vi.waitFor(() => expect(screen.queryByText(message)).not.toBeInTheDocument());
    },
  );

  it('offers another try on the suggested routes', async () => {
    const { backend, recover } = failing('routes');
    await renderApp({ path: '/guest/routes', user: 'guest', backend });
    const alert = await alertSaying('Something went wrong. Try again.');

    recover();
    await tryAgain(alert);

    await vi.waitFor(() => expect(screen.queryByRole('alert')).not.toBeInTheDocument());
  });

  it('offers another try on the accounts', async () => {
    const { backend, recover } = failing('accounts');
    await renderApp({ path: '/admin', user: 'admin', backend });
    await screen.findByText('Something went wrong. Try again.', {}, AFTER_RETRY).catch(() => null);
    const retry = await screen.findByRole('button', { name: 'Try again' }, AFTER_RETRY);

    recover();
    await act(async () => {
      fireEvent.click(retry);
    });

    expect(await screen.findByText('Rui Matos')).toBeInTheDocument();
  });

  it('says the bikes and hubs of the command menu could not be loaded', async () => {
    const { backend } = failing('fleet', 'hubs');
    await renderApp({ path: '/maintenance', user: 'operator', backend });
    await act(async () => {
      fireEvent.keyDown(window, { key: 'k', metaKey: IS_MAC, ctrlKey: !IS_MAC });
    });

    expect(await alertSaying('Bikes and hubs could not be loaded.')).toBeInTheDocument();
  });

  it('says so in Portuguese', async () => {
    await i18n.changeLanguage('pt');
    const { backend } = failing('fleet');
    await renderApp({ path: '/fleet', user: 'operator', backend });

    const alert = await alertSaying('Não foi possível carregar as bicicletas.');

    expect(within(alert).getByRole('button', { name: 'Tentar novamente' })).toBeInTheDocument();
  });

  it('does not call a trip missing when it could not be read', async () => {
    const { backend, recover } = failing('trip');
    await renderApp({ path: '/guest/trips/trip-past-1', user: 'guest', backend });
    const alert = await alertSaying('We could not load this trip.');
    expect(screen.queryByText('We could not find this trip')).not.toBeInTheDocument();

    recover();
    await tryAgain(alert);

    expect(await screen.findByRole('heading', { level: 1, name: /Ended/ })).toBeInTheDocument();
  });

  it('does not call a route missing when it could not be read', async () => {
    const { backend } = failing('route');
    await renderApp({ path: '/guest/routes/any', user: 'guest', backend });

    expect(await alertSaying('We could not load this route.')).toBeInTheDocument();
    expect(screen.queryByText('This route no longer exists.')).not.toBeInTheDocument();
  });
});

describe('a failed background refresh (RIA-1138)', () => {
  const nextRefresh = () =>
    act(async () => {
      await vi.advanceTimersByTimeAsync(LIVE_REFRESH_MS + 2000);
    });

  it('keeps the trip on screen', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const startedAt = new Date().toISOString();
    const riding: Trip = {
      id: 'trip-1',
      status: 'IN_USE',
      vehicleCode: 'EB-401',
      requestedAt: startedAt,
      startedAt,
      endedAt: null,
      endHubId: null,
    };
    const trip = vi
      .fn<Backend['trip']>()
      .mockRejectedValue(new ProblemError(404, 'Trip not found', null, []))
      .mockResolvedValueOnce(riding);
    const backend = { ...createDemoBackend({ latencyMs: 0 }), trip };
    await renderApp({ path: '/guest/trips/trip-1', user: 'guest', backend });
    await screen.findByRole('heading', { level: 1, name: /Riding/ });

    await nextRefresh();

    expect(await alertSaying('We could not load this trip.')).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: /Riding/ })).toBeInTheDocument();
    expect(screen.queryByText('We could not find this trip')).not.toBeInTheDocument();
  });

  it('keeps the route on screen', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const route = vi
      .fn<Backend['route']>()
      .mockRejectedValue(new ProblemError(500, 'Server error', null, []))
      .mockResolvedValueOnce({
        id: 'r-1',
        name: 'Riverside loop',
        hotelId: 'h-1',
        publishedAt: '2026-12-01T10:00:00Z',
        stops: [{ hubId: 'hub-1', name: 'Marés Centro' }],
        bookableBikesAtStart: 2,
      });
    const backend = { ...createDemoBackend({ latencyMs: 0 }), route };
    await renderApp({ path: '/guest/routes/r-1', user: 'guest', backend });
    await screen.findByRole('heading', { level: 1, name: 'Riverside loop' });

    await nextRefresh();

    expect(await alertSaying('We could not load this route.')).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: 'Riverside loop' })).toBeInTheDocument();
  });
});
