import { act, fireEvent, screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { HOTELS } from '../../backend/hotels';
import { ProblemError } from '../../backend/problem';
import i18n from '../../i18n';
import type { CurrentUser } from '../auth/api';
import { personaUser, renderApp } from '../../testing/renderApp';

// RIA-1099: the hotel backoffice sets the rules of use and the capacity of its hubs (RIA-96).

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

async function rulesOfUse(backend?: Backend) {
  await renderApp({ path: '/hotel?tab=settings', user: 'manager', backend });
  return screen.findByRole('region', { name: 'Rules of use' });
}

async function hubCapacity(user: CurrentUser | 'admin', backend?: Backend) {
  await renderApp({ path: '/hotel?tab=settings', user, backend });
  return screen.findByRole('region', { name: 'Hub capacity' });
}

async function type(field: HTMLElement, value: string) {
  await act(async () => {
    fireEvent.change(field, { target: { value } });
  });
}

describe('Rules of use', () => {
  it('shows the maximum trip duration in hours', async () => {
    const panel = await rulesOfUse();

    expect(await within(panel).findByLabelText('Maximum trip duration (hours)')).toHaveValue('3');
  });

  it('sets the maximum trip duration to 2 hours', async () => {
    const backend = createDemoBackend({ latencyMs: 0 });
    const panel = await rulesOfUse(backend);
    await type(await within(panel).findByLabelText('Maximum trip duration (hours)'), '2');

    await act(async () => {
      fireEvent.click(within(panel).getByRole('button', { name: 'Save' }));
    });

    expect(await within(panel).findByRole('status')).toHaveTextContent(
      'Trips that start from now on can last up to 2 h.',
    );
    expect((await backend.usageRule()).maxTripDurationMinutes).toBe(120);
  });

  it('accepts a duration with a comma for the decimals', async () => {
    const backend = createDemoBackend({ latencyMs: 0 });
    const panel = await rulesOfUse(backend);
    await type(await within(panel).findByLabelText('Maximum trip duration (hours)'), '1,5');

    await act(async () => {
      fireEvent.click(within(panel).getByRole('button', { name: 'Save' }));
    });

    await within(panel).findByRole('status');
    expect((await backend.usageRule()).maxTripDurationMinutes).toBe(90);
  });

  it.each(['0.2', '25', 'two', ''])('refuses %o before sending anything', async (value) => {
    const changeUsageRule = vi.fn();
    const panel = await rulesOfUse({ ...createDemoBackend({ latencyMs: 0 }), changeUsageRule });
    const field = await within(panel).findByLabelText('Maximum trip duration (hours)');
    await type(field, value);

    await act(async () => {
      fireEvent.click(within(panel).getByRole('button', { name: 'Save' }));
    });

    expect(field).toHaveAttribute('aria-invalid', 'true');
    expect(field).toHaveAccessibleDescription('Enter a duration from 0.25 to 24 hours.');
    expect(changeUsageRule).not.toHaveBeenCalled();
  });
});

describe('Hub capacity', () => {
  // The backend lets a manager change their hotel's hubs and the tourist spots, which belong to no
  // hotel of the group (HubEditor), but not another hotel's hubs.
  it("lists the hubs of the manager's hotel and the tourist spots", async () => {
    const panel = await hubCapacity({ ...personaUser('manager'), hotelId: HOTELS[1].id });

    expect(await within(panel).findByLabelText('Capacity of Marés Praia')).toHaveValue('10');
    expect(within(panel).getByLabelText('Capacity of Farol da Barra')).toBeInTheDocument();
    expect(within(panel).queryByLabelText('Capacity of Marés Centro')).not.toBeInTheDocument();
  });

  it('lists every hub to an admin', async () => {
    const panel = await hubCapacity('admin');

    expect(await within(panel).findByLabelText('Capacity of Marés Centro')).toBeInTheDocument();
    expect(within(panel).getByLabelText('Capacity of Farol da Barra')).toBeInTheDocument();
  });

  it('changes the capacity of a hub with its Save button', async () => {
    const backend = createDemoBackend({ latencyMs: 0 });
    const panel = await hubCapacity({ ...personaUser('manager'), hotelId: HOTELS[1].id }, backend);
    const field = await within(panel).findByLabelText('Capacity of Marés Praia');
    await type(field, '14');

    await act(async () => {
      fireEvent.click(
        within(panel).getByRole('button', { name: 'Save the capacity of Marés Praia' }),
      );
    });

    expect(await within(panel).findByRole('status')).toHaveTextContent(
      'Marés Praia now takes 14 bikes.',
    );
    expect((await backend.hubs()).find((h) => h.id === 'h-praia')?.capacity).toBe(14);
  });

  it('says to move bikes first when the capacity is below the docked bikes', async () => {
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      changeHubCapacity: vi
        .fn()
        .mockRejectedValue(new ProblemError(409, 'Capacity below docked bikes', null, [])),
    };
    const panel = await hubCapacity('admin', backend);
    const field = await within(panel).findByLabelText('Capacity of Marés Centro');
    await type(field, '1');

    await act(async () => {
      fireEvent.click(
        within(panel).getByRole('button', { name: 'Save the capacity of Marés Centro' }),
      );
    });

    expect(await within(panel).findByRole('alert')).toHaveTextContent(
      'More bikes are docked there now. Move some first.',
    );
  });

  // At most 50 slots (Product Owner, RIA-1154).
  it.each(['0', '51', '1000'])('refuses a capacity of %s, outside 1 to 50', async (capacity) => {
    const changeHubCapacity = vi.fn();
    const panel = await hubCapacity('admin', {
      ...createDemoBackend({ latencyMs: 0 }),
      changeHubCapacity,
    });
    const field = await within(panel).findByLabelText('Capacity of Marés Centro');
    await type(field, capacity);

    await act(async () => {
      fireEvent.click(
        within(panel).getByRole('button', { name: 'Save the capacity of Marés Centro' }),
      );
    });

    expect(field).toHaveAccessibleDescription('Enter a whole number of bikes, from 1 to 50.');
    expect(changeHubCapacity).not.toHaveBeenCalled();
  });
});

describe('Allowed vehicle types (RIA-3823)', () => {
  it('saves updated allowed vehicle types for a hotel', async () => {
    const backend = createDemoBackend({ latencyMs: 0 });
    const panel = await rulesOfUse(backend);
    const form = await within(panel).findByRole('form', { name: 'Marés Centro' });
    const scooterBox = within(form).getByRole('checkbox', { name: 'E-scooter' });

    await act(async () => {
      fireEvent.click(scooterBox);
    });
    await act(async () => {
      fireEvent.click(
        within(form).getByRole('button', {
          name: 'Save allowed vehicle types for Marés Centro',
        }),
      );
    });

    expect(await within(form).findByRole('status')).toHaveTextContent(
      'Allowed vehicle types saved for Marés Centro.',
    );
    const rules = await backend.hotelVehicleTypeRules();
    expect(rules.find((r) => r.hotelName === 'Marés Centro')?.allowedTypes).toEqual(['E_BIKE']);
  });

  it('refuses saving when no vehicle type is selected', async () => {
    const changeHotelVehicleTypeRule = vi.fn();
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      changeHotelVehicleTypeRule,
    };
    const panel = await rulesOfUse(backend);
    const form = await within(panel).findByRole('form', { name: 'Marés Centro' });

    await act(async () => {
      fireEvent.click(within(form).getByRole('checkbox', { name: 'E-bike' }));
      fireEvent.click(within(form).getByRole('checkbox', { name: 'E-scooter' }));
    });
    await act(async () => {
      fireEvent.click(
        within(form).getByRole('button', {
          name: 'Save allowed vehicle types for Marés Centro',
        }),
      );
    });

    expect(await within(form).findByRole('alert')).toHaveTextContent(
      'At least one vehicle type must be allowed.',
    );
    expect(changeHotelVehicleTypeRule).not.toHaveBeenCalled();
  });
});
