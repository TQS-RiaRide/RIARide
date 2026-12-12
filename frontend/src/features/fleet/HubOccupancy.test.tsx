import { render, screen } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { DashboardHub } from '../../backend/types';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import HubOccupancy from './HubOccupancy';

// The occupancy panel shows the level the backend classified (RIA-120).

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

describe('HubOccupancy', () => {
  requirement('RIA-120');

  it('shows the level the backend gives, not one computed in the browser', () => {
    const hub: DashboardHub = {
      id: 'h1',
      name: 'Marés Praia',
      hotel: null,
      capacity: 10,
      dockedBikes: 5,
      freeSlots: 5,
      occupancy: 'ALMOST_EMPTY',
    };

    render(
      <HubOccupancy
        hubs={[hub]}
        loading={false}
        selectedHubId={null}
        onSelect={vi.fn()}
        onRegisterHub={vi.fn()}
      />,
    );

    expect(screen.getByRole('button', { name: /^Marés Praia/ })).toHaveAccessibleName(
      /Almost empty/,
    );
  });
});
