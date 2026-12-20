import { act, fireEvent, screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { ProblemError } from '../../backend/problem';
import type { PublishRouteRequest, SuggestedRoute } from '../../backend/types';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import { HOTELS } from '../../backend/hotels';
import { personaUser, renderApp } from '../../testing/renderApp';

// Publishing a suggested route in the backoffice (RIA-115): it starts at a hotel's hub and comes
// back to it, with the stops in between in order (Product Owner, 2 December).

requirement('RIA-115');

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

// The routes below start at Marés Praia, so they are published by its manager (RIA-1132).
const praiaManager = { ...personaUser('manager'), hotelId: HOTELS[1].id };

function demoWith(overrides: Partial<Backend>): Backend {
  return { ...createDemoBackend({ latencyMs: 0 }), ...overrides };
}

function published(request: PublishRouteRequest): SuggestedRoute {
  return {
    id: 'r-new',
    name: request.name,
    hotelId: '00000000-0000-0000-0000-000000000002',
    publishedAt: '2026-12-02T10:00:00Z',
    stops: request.hubIds.map((hubId) => ({ hubId, name: hubId })),
    bookableBikesAtStart: 2,
  };
}

async function form() {
  const panel = await screen.findByRole('region', { name: 'Suggested routes' });
  await within(panel).findAllByRole('option', { name: 'Marés Praia' });
  return panel;
}

function choose(panel: HTMLElement, label: string, hubName: string) {
  const select = within(panel).getByRole('combobox', { name: label });
  const option = within(select).getByRole('option', { name: hubName });
  fireEvent.change(select, { target: { value: (option as HTMLOptionElement).value } });
}

async function submit(panel: HTMLElement) {
  await act(async () => {
    fireEvent.click(within(panel).getByRole('button', { name: 'Publish route' }));
  });
}

describe('publishing a suggested route', () => {
  it('starts and ends at the chosen hotel and keeps the stops in order', async () => {
    const publishRoute = vi.fn(async (request: PublishRouteRequest) => published(request));
    await renderApp({
      path: '/hotel?tab=routes',
      user: praiaManager,
      backend: demoWith({ publishRoute }),
    });

    const panel = await form();
    fireEvent.change(within(panel).getByRole('textbox', { name: 'Route name' }), {
      target: { value: 'Ria em família' },
    });
    choose(panel, 'Starts and ends at', 'Marés Praia');
    choose(panel, 'Stop 1', 'Centro Histórico');
    fireEvent.click(within(panel).getByRole('button', { name: 'Add a stop' }));
    choose(panel, 'Stop 2', 'Marés Salinas');
    expect(
      within(panel).getByText('Marés Praia → Centro Histórico → Marés Salinas → Marés Praia'),
    ).toBeInTheDocument();
    await submit(panel);

    expect(publishRoute).toHaveBeenCalledWith({
      name: 'Ria em família',
      hubIds: ['h-praia', 'h-historico', 'h-salinas', 'h-praia'],
    });
    expect(await within(panel).findByRole('status')).toHaveTextContent(
      'Route “Ria em família” published. Guests can open it now.',
    );
  });

  it('offers only hotel hubs as the start', async () => {
    await renderApp({ path: '/hotel?tab=routes', user: praiaManager });

    const panel = await form();
    const start = within(panel).getByRole('combobox', { name: 'Starts and ends at' });
    expect(within(start).queryByRole('option', { name: 'Centro Histórico' })).toBeNull();
  });

  // RIA-1132: a manager may only publish routes from their own hotel, so it is the only start.
  it('offers a manager only the hub of the hotel they manage as the start', async () => {
    await renderApp({ path: '/hotel?tab=routes', user: praiaManager });

    const panel = await form();
    const start = within(panel).getByRole('combobox', { name: 'Starts and ends at' });
    expect(
      within(start)
        .getAllByRole('option')
        .map((option) => option.textContent),
    ).toEqual(['Choose a hotel', 'Marés Praia']);
  });

  it('offers an admin the hub of every hotel as the start', async () => {
    await renderApp({ path: '/hotel?tab=routes', user: 'admin' });

    const panel = await form();
    const start = within(panel).getByRole('combobox', { name: 'Starts and ends at' });
    expect(
      within(start)
        .getAllByRole('option')
        .map((option) => option.textContent),
    ).toEqual(['Choose a hotel', 'Marés Centro', 'Marés Praia', 'Marés Salinas']);
  });

  it('removes a stop', async () => {
    const publishRoute = vi.fn(async (request: PublishRouteRequest) => published(request));
    await renderApp({
      path: '/hotel?tab=routes',
      user: 'admin',
      backend: demoWith({ publishRoute }),
    });

    const panel = await form();
    fireEvent.change(within(panel).getByRole('textbox', { name: 'Route name' }), {
      target: { value: 'Volta' },
    });
    choose(panel, 'Starts and ends at', 'Marés Praia');
    choose(panel, 'Stop 1', 'Centro Histórico');
    fireEvent.click(within(panel).getByRole('button', { name: 'Add a stop' }));
    choose(panel, 'Stop 2', 'Marés Salinas');
    fireEvent.click(within(panel).getByRole('button', { name: 'Remove stop 2' }));
    await submit(panel);

    expect(publishRoute).toHaveBeenCalledWith({
      name: 'Volta',
      hubIds: ['h-praia', 'h-historico', 'h-praia'],
    });
  });

  it.each([
    ['no name', '', 'Centro Histórico', 'Give the route a name of up to 80 characters.'],
    ['no stop', 'Volta', '', 'Add at least one stop between the start and the return.'],
    [
      'the hotel again as the only stop',
      'Volta',
      'Marés Praia',
      'Two stops in a row cannot be the same hub.',
    ],
  ])('refuses a route with %s before asking the platform', async (_case, name, stop, message) => {
    const publishRoute = vi.fn();
    await renderApp({
      path: '/hotel?tab=routes',
      user: praiaManager,
      backend: demoWith({ publishRoute }),
    });

    const panel = await form();
    fireEvent.change(within(panel).getByRole('textbox', { name: 'Route name' }), {
      target: { value: name },
    });
    choose(panel, 'Starts and ends at', 'Marés Praia');
    if (stop) choose(panel, 'Stop 1', stop);
    await submit(panel);

    expect(within(panel).getByRole('alert')).toHaveTextContent(message);
    expect(publishRoute).not.toHaveBeenCalled();
  });

  // AI review of #129: the error is announced on the field it is about, and goes once fixed.
  it('links the stop error to the stop field and clears it once the stop is chosen', async () => {
    await renderApp({
      path: '/hotel?tab=routes',
      user: praiaManager,
      backend: demoWith({ publishRoute: vi.fn() }),
    });

    const panel = await form();
    fireEvent.change(within(panel).getByRole('textbox', { name: 'Route name' }), {
      target: { value: 'Volta' },
    });
    choose(panel, 'Starts and ends at', 'Marés Praia');
    await submit(panel);

    const alert = within(panel).getByRole('alert');
    const stop = within(panel).getByRole('combobox', { name: 'Stop 1' });
    expect(stop).toHaveAttribute('aria-describedby', alert.id);
    choose(panel, 'Stop 1', 'Centro Histórico');
    expect(within(panel).queryByRole('alert')).not.toBeInTheDocument();
    expect(stop).not.toHaveAttribute('aria-invalid');
  });

  it('links the start error to the start field', async () => {
    await renderApp({
      path: '/hotel?tab=routes',
      user: praiaManager,
      backend: demoWith({ publishRoute: vi.fn() }),
    });

    const panel = await form();
    fireEvent.change(within(panel).getByRole('textbox', { name: 'Route name' }), {
      target: { value: 'Volta' },
    });
    await submit(panel);

    expect(within(panel).getByRole('combobox', { name: 'Starts and ends at' })).toHaveAttribute(
      'aria-describedby',
      within(panel).getByRole('alert').id,
    );
  });

  it.each([
    [403, 'You can only publish routes that start at the hotel you manage.'],
    [400, 'The platform refused this route. Check that it starts and ends at the same hotel.'],
  ])('explains a refused route (%i)', async (status, message) => {
    const backend = demoWith({
      publishRoute: async () => {
        throw new ProblemError(status, 'Refused', null, []);
      },
    });
    await renderApp({ path: '/hotel?tab=routes', user: praiaManager, backend });

    const panel = await form();
    fireEvent.change(within(panel).getByRole('textbox', { name: 'Route name' }), {
      target: { value: 'Volta' },
    });
    choose(panel, 'Starts and ends at', 'Marés Praia');
    choose(panel, 'Stop 1', 'Centro Histórico');
    await submit(panel);

    expect(await within(panel).findByRole('alert')).toHaveTextContent(message);
  });

  it('lists the published routes with their hubs', async () => {
    await renderApp({ path: '/hotel?tab=routes', user: praiaManager });

    const panel = await form();
    const list = within(panel).getByRole('list', { name: 'Published routes' });
    expect(await within(list).findAllByRole('listitem')).not.toHaveLength(0);
  });
});
