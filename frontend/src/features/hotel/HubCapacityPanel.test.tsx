import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, fireEvent, render, screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { BackendProvider } from '../../backend/BackendContext';
import { createDemoBackend } from '../../backend/demoBackend';
import { HOTELS } from '../../backend/hotels';
import { ProblemError } from '../../backend/problem';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import { personaUser } from '../../testing/renderApp';
import type { CurrentUser } from '../auth/api';
import { AuthContext, type AuthContextValue } from '../auth/authContext';
import HubCapacityPanel from './HubCapacityPanel';

requirement('RIA-96');

function renderPanel(backend: Backend, user: CurrentUser = personaUser('manager')) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  const auth: AuthContextValue = {
    state: { status: 'authenticated', user },
    login: vi.fn(),
    logout: vi.fn(),
    getToken: vi.fn().mockResolvedValue('token'),
  };
  return render(
    <QueryClientProvider client={queryClient}>
      <AuthContext.Provider value={auth}>
        <BackendProvider backend={backend}>
          <HubCapacityPanel />
        </BackendProvider>
      </AuthContext.Provider>
    </QueryClientProvider>,
  );
}

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

describe('HubCapacityPanel', () => {
  it('shows a loading skeleton before hubs resolve', () => {
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      hubs: () => new Promise(() => undefined),
    };

    renderPanel(backend, { ...personaUser('manager'), hotelId: HOTELS[1].id });

    expect(screen.getByRole('region', { name: 'Hub capacity' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Save the capacity/ })).not.toBeInTheDocument();
  });

  it('shows a load error and retries when clicked', async () => {
    const hubs = vi
      .fn<Backend['hubs']>()
      .mockRejectedValueOnce(new Error('network down'))
      .mockResolvedValueOnce([
        {
          id: 'h-praia',
          name: 'Marés Praia',
          kind: 'HOTEL',
          hotel: 'Marés Praia',
          capacity: 10,
          dockedBikes: 3,
          freeSlots: 7,
          latitude: 40.64,
          longitude: -8.75,
        },
      ]);
    const backend: Backend = { ...createDemoBackend({ latencyMs: 0 }), hubs };

    renderPanel(backend, { ...personaUser('manager'), hotelId: HOTELS[1].id });

    expect(
      await screen.findByText('The hubs could not be loaded. Try again in a moment.'),
    ).toBeInTheDocument();
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: 'Try again' }));
    });
    expect(await screen.findByLabelText('Capacity of Marés Praia')).toHaveValue('10');
    expect(hubs).toHaveBeenCalledTimes(2);
  });

  it('shows the empty message when no hubs are editable by the user', async () => {
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      hubs: async () => [
        {
          id: 'h-centro',
          name: 'Marés Centro',
          kind: 'HOTEL',
          hotel: 'Marés Centro',
          capacity: 12,
          dockedBikes: 4,
          freeSlots: 8,
          latitude: 40.64,
          longitude: -8.64,
        },
      ],
    };

    renderPanel(backend, { ...personaUser('manager'), hotelId: HOTELS[1].id });

    expect(await screen.findByText('There are no hubs at your hotel yet.')).toBeInTheDocument();
  });

  it('filters hubs for a hotel manager and shows all hubs for an admin', async () => {
    const backend = createDemoBackend({ latencyMs: 0 });
    const manager = { ...personaUser('manager'), hotelId: HOTELS[1].id };
    const { unmount } = renderPanel(backend, manager);

    expect(await screen.findByLabelText('Capacity of Marés Praia')).toBeInTheDocument();
    expect(screen.queryByLabelText('Capacity of Marés Centro')).not.toBeInTheDocument();
    unmount();

    renderPanel(backend, personaUser('admin'));
    expect(await screen.findByLabelText('Capacity of Marés Praia')).toBeInTheDocument();
    expect(await screen.findByLabelText('Capacity of Marés Centro')).toBeInTheDocument();
  });

  it('saves a valid capacity and shows confirmation', async () => {
    const changeHubCapacity = vi.fn<Backend['changeHubCapacity']>().mockResolvedValue({
      id: 'h-praia',
      name: 'Marés Praia',
      capacity: 14,
      dockedBikes: 3,
      freeSlots: 11,
    });
    const backend: Backend = { ...createDemoBackend({ latencyMs: 0 }), changeHubCapacity };

    renderPanel(backend, personaUser('admin'));
    const input = await screen.findByLabelText('Capacity of Marés Praia');
    fireEvent.change(input, { target: { value: '14' } });
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: 'Save the capacity of Marés Praia' }));
    });

    expect(changeHubCapacity).toHaveBeenCalledWith('h-praia', 14);
    expect(await screen.findByRole('status')).toHaveTextContent('Marés Praia now takes 14 bikes.');
  });

  it.each(['0', '51', '1.5', 'abc'])(
    'rejects invalid capacity %s without calling the backend',
    async (value) => {
      const changeHubCapacity = vi.fn<Backend['changeHubCapacity']>();
      const backend: Backend = { ...createDemoBackend({ latencyMs: 0 }), changeHubCapacity };

      renderPanel(backend, personaUser('admin'));
      const input = await screen.findByLabelText('Capacity of Marés Praia');
      fireEvent.change(input, { target: { value } });
      await act(async () => {
        fireEvent.click(screen.getByRole('button', { name: 'Save the capacity of Marés Praia' }));
      });

      expect(input).toHaveAttribute('aria-invalid', 'true');
      expect(screen.getByRole('alert')).toHaveTextContent(
        'Enter a whole number of bikes, from 1 to 50.',
      );
      expect(changeHubCapacity).not.toHaveBeenCalled();
    },
  );

  it.each([
    [409, 'More bikes are docked there now. Move some first.'],
    [403, 'You can only change the hubs of your hotel.'],
    [400, 'Enter a whole number of bikes, from 1 to 50.'],
  ])('maps HTTP %s errors to the translated alert message', async (status, message) => {
    const changeHubCapacity = vi
      .fn<Backend['changeHubCapacity']>()
      .mockRejectedValue(new ProblemError(status, 'Error', 'Rejected', []));
    const backend: Backend = { ...createDemoBackend({ latencyMs: 0 }), changeHubCapacity };

    renderPanel(backend, personaUser('admin'));
    const panel = screen.getByRole('region', { name: 'Hub capacity' });
    const input = await within(panel).findByLabelText('Capacity of Marés Praia');
    fireEvent.change(input, { target: { value: '12' } });
    await act(async () => {
      fireEvent.click(
        within(panel).getByRole('button', { name: 'Save the capacity of Marés Praia' }),
      );
    });

    expect(await within(panel).findByRole('alert')).toHaveTextContent(message);
  });
});
