import { screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { ProblemError } from '../../backend/problem';
import type { SuggestedRoute } from '../../backend/types';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import { renderApp } from '../../testing/renderApp';

// The suggested routes a guest sees (RIA-116): every route, those from their hotel first as the
// platform orders them, and, when one is opened, its hubs in order and the bikes they can book at
// the first hub (BR12).

requirement('RIA-116');

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

const FAMILY: SuggestedRoute = {
  id: 'r-family',
  name: 'Ria em família',
  hotelId: '00000000-0000-0000-0000-000000000002',
  publishedAt: '2026-12-02T10:00:00Z',
  stops: [
    { hubId: 'h-praia', name: 'Marés Praia' },
    { hubId: 'h-historico', name: 'Centro Histórico' },
    { hubId: 'h-salinas', name: 'Marés Salinas' },
    { hubId: 'h-praia', name: 'Marés Praia' },
  ],
  bookableBikesAtStart: 3,
};

const ART: SuggestedRoute = {
  ...FAMILY,
  id: 'r-art',
  name: 'Arte Nova',
  stops: [
    { hubId: 'h-centro', name: 'Marés Centro' },
    { hubId: 'h-historico', name: 'Centro Histórico' },
    { hubId: 'h-centro', name: 'Marés Centro' },
  ],
  bookableBikesAtStart: 0,
};

function demoWith(overrides: Partial<Backend>): Backend {
  return { ...createDemoBackend({ latencyMs: 0 }), ...overrides };
}

describe('the suggested routes', () => {
  it('lists every route in the order the platform gives', async () => {
    const backend = demoWith({ routes: async () => [FAMILY, ART] });
    await renderApp({ path: '/guest/routes', user: 'guest', backend });

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Suggested routes' }),
    ).toBeInTheDocument();
    const links = await screen.findAllByRole('link', { name: /Ria em família|Arte Nova/ });
    expect(links.map((link) => link.textContent)).toEqual([
      expect.stringContaining('Ria em família'),
      expect.stringContaining('Arte Nova'),
    ]);
    expect(links[0]).toHaveTextContent(
      'Marés Praia → Centro Histórico → Marés Salinas → Marés Praia',
    );
  });

  it('says when no route is published yet', async () => {
    const backend = demoWith({ routes: async () => [] });
    await renderApp({ path: '/guest/routes', user: 'guest', backend });

    expect(await screen.findByText('No routes yet')).toBeInTheDocument();
  });

  it('is reached from the guest tabs', async () => {
    await renderApp({ path: '/guest', user: 'guest' });

    const nav = await screen.findByRole('navigation', { name: /guest/i });
    expect(within(nav).getByRole('link', { name: 'Routes' })).toHaveAttribute(
      'href',
      '/guest/routes',
    );
  });
});

describe('an opened route', () => {
  it('shows its hubs in order and the bikes to book at the first hub', async () => {
    const backend = demoWith({ route: async () => FAMILY });
    await renderApp({ path: '/guest/routes/r-family', user: 'guest', backend });

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Ria em família' }),
    ).toBeInTheDocument();
    const stops = screen.getByRole('list', { name: 'Hubs of the route, in order' });
    expect(
      within(stops)
        .getAllByRole('listitem')
        .map((item) => item.textContent),
    ).toEqual([
      expect.stringContaining('Marés Praia'),
      expect.stringContaining('Centro Histórico'),
      expect.stringContaining('Marés Salinas'),
      expect.stringContaining('Marés Praia'),
    ]);
    expect(screen.getByText('3 bikes to book at Marés Praia now')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'See the bikes at Marés Praia' })).toHaveAttribute(
      'href',
      '/guest?hub=h-praia',
    );
  });

  it('says when no bike can be booked at the first hub', async () => {
    const backend = demoWith({ route: async () => ART });
    await renderApp({ path: '/guest/routes/r-art', user: 'guest', backend });

    expect(
      await screen.findByText('No bikes to book at Marés Centro right now'),
    ).toBeInTheDocument();
  });

  it('says when the route does not exist', async () => {
    const backend = demoWith({
      route: async () => {
        throw new ProblemError(404, 'Route not found', null, []);
      },
    });
    await renderApp({ path: '/guest/routes/missing', user: 'guest', backend });

    expect(await screen.findByRole('alert')).toHaveTextContent('This route no longer exists.');
  });
});
