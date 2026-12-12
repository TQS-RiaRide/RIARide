import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, renderHook, waitFor } from '@testing-library/react';
import type { ReactNode } from 'react';
import { describe, expect, it } from 'vitest';
import { requirement } from '../test/xray';
import type { Backend } from './Backend';
import { BackendProvider } from './BackendContext';
import { createDemoBackend } from './demoBackend';
import {
  keys,
  useAssignTicket,
  useChangeHubCapacity,
  useOpenTicket,
  useRegisterHub,
} from './queries';

requirement('RIA-120');

function setup() {
  const backend: Backend = createDemoBackend({ latencyMs: 0 });
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={client}>
      <BackendProvider backend={backend}>{children}</BackendProvider>
    </QueryClientProvider>
  );
  return { backend, client, wrapper };
}

async function withFetchedDashboard() {
  const context = setup();
  await context.client.fetchQuery({
    queryKey: keys.fleetDashboard,
    queryFn: () => context.backend.fleetDashboard(),
  });
  expect(context.client.getQueryState(keys.fleetDashboard)?.isInvalidated).toBe(false);
  return context;
}

const isInvalidated = (client: QueryClient) =>
  client.getQueryState(keys.fleetDashboard)?.isInvalidated;

describe('the fleet dashboard is read again after a change it shows', () => {
  it('when a ticket is opened', async () => {
    const { client, wrapper } = await withFetchedDashboard();
    const { result } = renderHook(() => useOpenTicket(), { wrapper });

    await act(() =>
      result.current.mutateAsync({ vehicleCode: 'EB-101', description: 'Flat tyre.' }),
    );

    await waitFor(() => expect(isInvalidated(client)).toBe(true));
  });

  it('when a hub is registered', async () => {
    const { client, wrapper } = await withFetchedDashboard();
    const { result } = renderHook(() => useRegisterHub(), { wrapper });

    await act(() =>
      result.current.mutateAsync({
        name: 'Miradouro Fictício',
        kind: 'TOURIST_SPOT',
        hotel: null,
        latitude: 40.64,
        longitude: -8.65,
        capacity: 4,
      }),
    );

    await waitFor(() => expect(isInvalidated(client)).toBe(true));
  });

  it("when a hub's capacity changes", async () => {
    const { client, wrapper } = await withFetchedDashboard();
    const { result } = renderHook(() => useChangeHubCapacity(), { wrapper });

    await act(() => result.current.mutateAsync({ hubId: 'h-centro', capacity: 14 }));

    await waitFor(() => expect(isInvalidated(client)).toBe(true));
  });

  it('when a ticket is assigned to a technician', async () => {
    const { backend, client, wrapper } = await withFetchedDashboard();
    const [ticket] = await backend.tickets();
    if (!ticket) throw new Error('No demo ticket');
    const { result } = renderHook(() => useAssignTicket(), { wrapper });

    await act(() =>
      result.current.mutateAsync({ ticketId: ticket.id, technicianId: 'tech-tiago' }),
    );

    await waitFor(() => expect(isInvalidated(client)).toBe(true));
  });
});
