import { fireEvent, screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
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

const findMap = () => screen.findByRole('group', { name: 'Map of hubs and their occupancy' });

describe('Hub map on the fleet dashboard', () => {
  it('shows the occupancy of every hub', async () => {
    await renderApp({ path: '/fleet', user: 'operator' });

    const map = await findMap();

    expect(within(map).getAllByRole('link')).toHaveLength(5);
    expect(
      within(map).getByRole('link', { name: 'Marés Praia: 7 of 10 slots occupied' }),
    ).toBeInTheDocument();
  });

  it('selects the hub chosen on the map', async () => {
    await renderApp({ path: '/fleet', user: 'operator' });
    const map = await findMap();

    fireEvent.click(within(map).getByRole('link', { name: /Marés Praia/ }));

    expect(await within(map).findByRole('link', { name: /Marés Praia/ })).toHaveAttribute(
      'aria-current',
      'true',
    );
    expect(screen.getByRole('button', { name: /Marés Praia/, pressed: true })).toBeInTheDocument();
  });
});
