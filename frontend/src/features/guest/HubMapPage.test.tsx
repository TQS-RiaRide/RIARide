import { fireEvent, screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { NetworkError } from '../../backend/problem';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import { renderApp } from '../../testing/renderApp';

requirement('RIA-1150');

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

const demo = () => createDemoBackend({ latencyMs: 0 });
// A failed query is retried once, after a second.
const AFTER_RETRY = { timeout: 3000 };

async function open(backend: Backend = demo()) {
  return renderApp({ path: '/guest/map', user: 'guest', backend });
}

describe('HubMapPage', () => {
  it('is reached from the guest tabs', async () => {
    await renderApp({ path: '/guest', user: 'guest' });

    fireEvent.click(screen.getByRole('link', { name: 'Map' }));

    expect(await screen.findByRole('heading', { level: 1, name: 'Map' })).toBeInTheDocument();
  });

  it('shows every hub on the map with its available bikes and free slots', async () => {
    await open();

    const map = await screen.findByRole('group', { name: 'Map of stations' });

    expect(
      await within(map).findByRole('link', {
        name: 'Marés Praia: 4 bikes available, 3 free slots',
      }),
    ).toHaveAttribute('href', '/guest?hub=h-praia');
    expect(
      await within(map).findByRole('link', {
        name: 'Marés Centro: 10 bikes available, 0 free slots',
      }),
    ).toBeInTheDocument();
    expect(within(map).getAllByRole('link')).toHaveLength(5);
  });

  it('gives the same information as a list of links', async () => {
    await open();

    const list = await screen.findByRole('list', { name: 'All stations' });

    expect(within(list).getAllByRole('link')).toHaveLength(5);
    const praia = within(list).getByRole('link', { name: /Marés Praia/ });
    expect(praia).toHaveAttribute('href', '/guest?hub=h-praia');
    expect(await within(praia).findByText('4 bikes available')).toBeInTheDocument();
    expect(within(praia).getByText('3 free slots')).toBeInTheDocument();
    expect(within(praia).getByText('Hotel')).toBeInTheDocument();
  });

  it('opens the bikes of the chosen hub', async () => {
    await open();
    const map = await screen.findByRole('group', { name: 'Map of stations' });

    fireEvent.click(await within(map).findByRole('link', { name: /Marés Praia/ }));

    expect(await screen.findByRole('tab', { name: /Marés Praia/ })).toHaveAttribute(
      'aria-selected',
      'true',
    );
  });

  it('does not report zero bikes when they could not be read', async () => {
    const backend = demo();
    backend.hubVehicles = () => Promise.reject(new NetworkError());
    await open(backend);

    const list = await screen.findByRole('list', { name: 'All stations' });

    expect(await within(list).findAllByText('Bikes unknown', undefined, AFTER_RETRY)).toHaveLength(
      5,
    );
  });

  it('says when the hubs could not be loaded', async () => {
    const backend = demo();
    backend.hubs = () => Promise.reject(new NetworkError());
    await open(backend);

    expect(await screen.findByRole('alert', undefined, AFTER_RETRY)).toHaveTextContent(
      'The stations could not be loaded.',
    );
  });

  it('says when there are no hubs', async () => {
    const backend = demo();
    backend.hubs = () => Promise.resolve([]);
    await open(backend);

    expect(await screen.findByText('No stations yet')).toBeInTheDocument();
  });

  it('is written in Portuguese too', async () => {
    await i18n.changeLanguage('pt');
    await open();

    const map = await screen.findByRole('group', { name: 'Mapa das estações' });

    expect(
      await within(map).findByRole('link', {
        name: 'Marés Praia: 4 bicicletas disponíveis, 3 lugares livres',
      }),
    ).toBeInTheDocument();
  });
});
