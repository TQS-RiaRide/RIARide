import { act, fireEvent, render, screen } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { FleetVehicle } from '../../backend/types';
import i18n from '../../i18n';
import VehicleActions, { allowedChanges, canMoveVehicle } from './VehicleActions';

const BIKE: FleetVehicle = {
  id: 'v-1',
  code: 'EB-101',
  type: 'E_BIKE',
  status: 'AVAILABLE',
  batteryPct: 80,
  bookable: true,
  lockState: 'LOCKED',
  reportedHubId: 'h-1',
  lastTelemetryAt: '2026-12-11T10:00:00Z',
  hubId: 'h-1',
  hubName: 'Marés Centro',
  reportedHubName: null,
};

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

// RIA-1094: an open menu must not hide the rest of the page from assistive technology while it
// stays focusable (axe aria-hidden-focus): the skip link, the search and the workspaces menu.
describe('VehicleActions', () => {
  it('leaves the rest of the page exposed while the menu is open', async () => {
    render(
      <>
        <a href="#main">Skip to content</a>
        <VehicleActions
          vehicle={BIKE}
          onChangeStatus={vi.fn()}
          onMoveBike={vi.fn()}
          onOpenTicket={vi.fn()}
        />
      </>,
    );

    await act(async () => {
      fireEvent.keyDown(screen.getByRole('button', { name: 'Actions for EB-101' }), {
        key: 'Enter',
      });
    });

    expect(await screen.findByRole('menu')).toBeInTheDocument();
    expect(screen.getByText('Skip to content').closest('[aria-hidden="true"]')).toBeNull();
  });

  it('explains why moving is disabled for a reserved bike', async () => {
    render(
      <VehicleActions
        vehicle={{ ...BIKE, status: 'RESERVED' }}
        onChangeStatus={vi.fn()}
        onMoveBike={vi.fn()}
        onOpenTicket={vi.fn()}
      />,
    );

    await act(async () => {
      fireEvent.keyDown(screen.getByRole('button', { name: 'Actions for EB-101' }), {
        key: 'Enter',
      });
    });

    const moveItem = await screen.findByRole('menuitem', { name: 'Move bike' });
    expect(moveItem).toHaveAttribute('aria-disabled', 'true');
    expect(moveItem).toHaveAttribute('title', 'Only available or maintenance bikes can be moved.');
  });
});

describe('allowedChanges', () => {
  it('lets an available bike go to maintenance or be retired', () => {
    expect(allowedChanges('AVAILABLE')).toEqual(['MAINTENANCE', 'RETIRED']);
  });

  it('lets a bike in maintenance come back or be retired', () => {
    expect(allowedChanges('MAINTENANCE')).toEqual(['AVAILABLE', 'RETIRED']);
  });

  it('lets a reserved bike take any settable status', () => {
    expect(allowedChanges('RESERVED')).toEqual(['AVAILABLE', 'MAINTENANCE', 'RETIRED']);
  });

  // RIA-1139: bikes in use are now listed, and the platform refuses every manual change to one.
  it('offers no change, not even retiring, for a bike that is on a trip', () => {
    expect(allowedChanges('IN_USE')).toEqual([]);
  });

  it('allows no change once a bike is retired', () => {
    expect(allowedChanges('RETIRED')).toEqual([]);
  });
});

describe('canMoveVehicle', () => {
  it('allows moving an available bike or one in maintenance', () => {
    expect(canMoveVehicle(BIKE)).toBe(true);
    expect(canMoveVehicle({ ...BIKE, status: 'MAINTENANCE' })).toBe(true);
  });

  it('disables moving a reserved, in-use, retired, or id-less bike', () => {
    expect(canMoveVehicle({ ...BIKE, status: 'RESERVED' })).toBe(false);
    expect(canMoveVehicle({ ...BIKE, status: 'IN_USE', hubId: null, hubName: null })).toBe(false);
    expect(canMoveVehicle({ ...BIKE, status: 'RETIRED', hubId: null, hubName: null })).toBe(false);
    expect(canMoveVehicle({ ...BIKE, id: null })).toBe(false);
  });
});
