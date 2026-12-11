import { describe, expect, it, vi } from 'vitest';
import { requirement } from '../test/xray';
import { createDemoBackend } from './demoBackend';
import { createLiveBackend } from './liveBackend';
import { ProblemError } from './problem';
import { createRegistryStore } from './registry';

// Editing and removing hubs and routes (RIA-1149), in both adapters.

requirement('RIA-1149');

const HUB = {
  id: 'h-farol',
  name: 'Farol Novo',
  kind: 'TOURIST_SPOT',
  hotel: null,
  latitude: 40.65,
  longitude: -8.74,
  capacity: 6,
  dockedBikes: 0,
  freeSlots: 6,
};

const ROUTE = {
  id: 'r-1',
  name: 'Volta',
  hotelId: '00000000-0000-0000-0000-000000000002',
  publishedAt: '2026-12-02T10:00:00Z',
  stops: [{ hubId: 'h-praia', name: 'Marés Praia' }],
  bookableBikesAtStart: 1,
};

function live(answer: () => Response) {
  const fetchImpl = vi.fn<typeof fetch>(() => Promise.resolve(answer()));
  const backend = createLiveBackend({
    getToken: () => Promise.resolve('token'),
    registry: createRegistryStore(() => 'guest-a'),
    fetchImpl,
  });
  return { backend, fetchImpl };
}

const json = (body: unknown) => () =>
  new Response(JSON.stringify(body), { headers: { 'Content-Type': 'application/json' } });
const noContent = () => new Response(null, { status: 204 });

describe('the live backend', () => {
  it('sends the new name and position of a hub', async () => {
    const { backend, fetchImpl } = live(json(HUB));
    const request = { name: 'Farol Novo', latitude: 40.65, longitude: -8.74 };

    await expect(backend.updateHub('h-farol', request)).resolves.toEqual(HUB);

    expect(fetchImpl).toHaveBeenCalledWith(
      '/api/v1/hubs/h-farol',
      expect.objectContaining({ method: 'PUT', body: JSON.stringify(request) }),
    );
  });

  it('sends the new name and stops of a route', async () => {
    const { backend, fetchImpl } = live(json(ROUTE));
    const request = { name: 'Volta', hubIds: ['h-praia'] };

    await expect(backend.updateRoute('r-1', request)).resolves.toEqual(ROUTE);

    expect(fetchImpl).toHaveBeenCalledWith(
      '/api/v1/routes/r-1',
      expect.objectContaining({ method: 'PUT', body: JSON.stringify(request) }),
    );
  });

  it.each([
    ['hubs', (backend: ReturnType<typeof live>['backend']) => backend.removeHub('x')],
    ['routes', (backend: ReturnType<typeof live>['backend']) => backend.deleteRoute('x')],
  ])('deletes under /api/v1/%s', async (resource, remove) => {
    const { backend, fetchImpl } = live(noContent);

    await remove(backend);

    expect(fetchImpl).toHaveBeenCalledWith(
      `/api/v1/${resource}/x`,
      expect.objectContaining({ method: 'DELETE' }),
    );
  });
});

describe('the demo backend', () => {
  const demo = () => createDemoBackend({ latencyMs: 0 });

  it('keeps a hub on a suggested route', async () => {
    const backend = demo();
    const hub = await backend.registerHub({
      name: 'Ponte Nova',
      kind: 'TOURIST_SPOT',
      hotel: null,
      latitude: 40.65,
      longitude: -8.66,
      capacity: 4,
    });
    await backend.updateRoute('r-praia-farol', {
      name: 'Farol',
      hubIds: ['h-praia', hub.id, 'h-praia'],
    });

    await expect(backend.removeHub(hub.id)).rejects.toMatchObject({ title: 'Hub on a route' });

    await backend.deleteRoute('r-praia-farol');
    await backend.removeHub(hub.id);
    expect((await backend.hubs()).map((h) => h.id)).not.toContain(hub.id);
  });

  it('shows a renamed hub in the routes through it', async () => {
    const backend = demo();

    await backend.updateHub('h-farol', { name: 'Farol Novo', latitude: 40.65, longitude: -8.74 });

    const route = await backend.route('r-praia-farol');
    expect(route.stops[1]?.name).toBe('Farol Novo');
  });

  it('answers 404 for an unknown hub or route', async () => {
    const backend = demo();
    const request = { name: 'x', latitude: 0, longitude: 0 };

    await expect(backend.updateHub('nope', request)).rejects.toBeInstanceOf(ProblemError);
    await expect(backend.removeHub('nope')).rejects.toBeInstanceOf(ProblemError);
    await expect(backend.deleteRoute('nope')).rejects.toBeInstanceOf(ProblemError);
  });
});
