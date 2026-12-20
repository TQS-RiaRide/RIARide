import { screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import type { Hub, SuggestedRoute } from '../../backend/types';
import i18n from '../../i18n';
import { renderApp } from '../../testing/renderApp';

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

const HUB_PRAIA: Hub = {
  id: 'h-praia',
  name: 'Marés Praia',
  kind: 'HOTEL',
  hotel: null,
  latitude: 40.642,
  longitude: -8.665,
  capacity: 10,
  dockedBikes: 4,
  freeSlots: 6,
};

const HUB_CENTRO: Hub = {
  id: 'h-centro',
  name: 'Centro Histórico',
  kind: 'TOURIST_SPOT',
  hotel: null,
  latitude: 40.641,
  longitude: -8.653,
  capacity: 8,
  dockedBikes: 8,
  freeSlots: 0,
};

const HUB_SALINAS: Hub = {
  id: 'h-salinas',
  name: 'Marés Salinas',
  kind: 'HOTEL',
  hotel: null,
  latitude: 40.635,
  longitude: -8.65,
  capacity: 10,
  dockedBikes: 2,
  freeSlots: 8,
};

const ROUTE: SuggestedRoute = {
  id: 'r-family',
  name: 'Ria Loop',
  hotelId: '00000000-0000-0000-0000-000000000002',
  publishedAt: '2026-12-02T10:00:00Z',
  stops: [
    { hubId: 'h-praia', name: 'Marés Praia' },
    { hubId: 'h-centro', name: 'Centro Histórico' },
    { hubId: 'h-salinas', name: 'Marés Salinas' },
    { hubId: 'h-praia', name: 'Marés Praia' },
  ],
  bookableBikesAtStart: 3,
};

function demoWith(overrides: Partial<Backend>): Backend {
  return { ...createDemoBackend({ latencyMs: 0 }), ...overrides };
}

describe('RoutePage map', () => {
  it('draws the route path with combined stop numbers and marks a full hub as full (BR10)', async () => {
    const backend = demoWith({
      route: async () => ROUTE,
      hubs: async () => [HUB_PRAIA, HUB_CENTRO, HUB_SALINAS],
    });
    await renderApp({ path: '/guest/routes/r-family', user: 'guest', backend });

    const map = await screen.findByRole('group', { name: 'Ria Loop' });
    const startMarker = within(map).getByRole('link', { name: 'Marés Praia #1 · 4' });
    expect(startMarker).toHaveAttribute('aria-current', 'true');

    const fullMarker = within(map).getByRole('link', { name: 'Centro Histórico #2' });
    expect(fullMarker).toHaveClass('hubmap-full');
    expect(screen.queryByText(/Some stations on this route/)).not.toBeInTheDocument();
  });

  it('shows a notice when some route hubs are missing from the hubs list', async () => {
    const backend = demoWith({
      route: async () => ROUTE,
      hubs: async () => [HUB_PRAIA, HUB_CENTRO],
    });
    await renderApp({ path: '/guest/routes/r-family', user: 'guest', backend });

    await screen.findByRole('group', { name: 'Ria Loop' });
    expect(
      screen.getByText('Some stations on this route could not be shown on the map.'),
    ).toBeInTheDocument();
  });

  it('shows a load error with retry when hubs fail to load', async () => {
    const backend = demoWith({
      route: async () => ROUTE,
      hubs: async () => {
        throw new Error('offline');
      },
    });
    await renderApp({ path: '/guest/routes/r-family', user: 'guest', backend });

    expect(
      await screen.findByText('The stations could not be loaded.', {}, { timeout: 3000 }),
    ).toBeInTheDocument();
  });
});
