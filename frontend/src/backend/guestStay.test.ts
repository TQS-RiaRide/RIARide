import { describe, expect, it, vi } from 'vitest';
import { requirement } from '../test/xray';
import { createDemoBackend } from './demoBackend';
import { createLiveBackend } from './liveBackend';
import { InvalidResponseError } from './parse';
import { createRegistryStore } from './registry';

requirement('RIA-1142');

const STAY = { checkIn: '2026-11-10', checkOut: '2026-11-14', ended: true };

function liveBackendAnswering(status: number, body: unknown) {
  const fetchImpl = vi.fn<typeof fetch>(() =>
    Promise.resolve(
      new Response(JSON.stringify(body), {
        status,
        headers: { 'Content-Type': 'application/json' },
      }),
    ),
  );
  const backend = createLiveBackend({
    getToken: () => Promise.resolve('guest-token'),
    registry: createRegistryStore(() => 'guest-a'),
    fetchImpl,
  });
  return { backend, fetchImpl };
}

describe('the guest’s own stay', () => {
  it('is read from the guest’s own address', async () => {
    const { backend, fetchImpl } = liveBackendAnswering(200, STAY);

    await expect(backend.currentStay()).resolves.toEqual(STAY);
    expect(fetchImpl).toHaveBeenCalledWith('/api/v1/guests/me/stay', expect.anything());
  });

  it('is none for a user without a guest account', async () => {
    const { backend } = liveBackendAnswering(404, { title: 'Guest account not found' });

    await expect(backend.currentStay()).resolves.toBeNull();
  });

  it('is added by posting only the stay code', async () => {
    const next = { checkIn: '2026-11-29', checkOut: '2026-12-03', ended: false };
    const { backend, fetchImpl } = liveBackendAnswering(201, next);

    await expect(backend.addStay('K7M3Q9TX')).resolves.toEqual(next);
    const [url, init] = fetchImpl.mock.calls[0] ?? [];
    expect(url).toBe('/api/v1/guests/me/stays');
    expect(init?.method).toBe('POST');
    expect(JSON.parse(String(init?.body))).toEqual({ stayCode: 'K7M3Q9TX' });
  });

  it('refuses an answer that does not say whether the stay ended', async () => {
    const { backend } = liveBackendAnswering(200, { checkIn: '2026-11-10' });

    await expect(backend.currentStay()).rejects.toBeInstanceOf(InvalidResponseError);
  });

  it('has not ended for the demo guest, who may add one in the demo', async () => {
    const demo = createDemoBackend({ latencyMs: 0 });

    await expect(demo.currentStay()).resolves.toMatchObject({ ended: false });
    await expect(demo.addStay('K7M3Q9TX')).resolves.toMatchObject({ ended: false });
  });
});
