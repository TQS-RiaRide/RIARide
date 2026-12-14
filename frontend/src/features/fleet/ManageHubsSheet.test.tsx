import { act, fireEvent, screen, within } from '@testing-library/react';
import { toast } from 'sonner';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import { renderApp } from '../../testing/renderApp';

// Renaming, moving and removing hubs from the operator dashboard (RIA-1149): the form, the
// confirmation before a removal and the platform's refusals.

requirement('RIA-1149');

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  toast.dismiss();
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

function demo(): Backend {
  return createDemoBackend({ latencyMs: 0 });
}

// A hub with no bikes and on no route, which can be removed.
async function demoWithSpareHub(): Promise<Backend> {
  const backend = demo();
  await backend.registerHub({
    name: 'Ponte Nova',
    kind: 'TOURIST_SPOT',
    hotel: null,
    latitude: 40.65,
    longitude: -8.66,
    capacity: 4,
  });
  return backend;
}

async function openSheet(backend: Backend) {
  await renderApp({ path: '/fleet', user: 'operator', backend });
  await screen.findByRole('rowheader', { name: 'EB-101' });
  await act(async () => {
    fireEvent.click(screen.getByRole('button', { name: 'Manage hubs' }));
  });
  const sheet = await screen.findByRole('dialog', { name: 'Manage hubs' });
  await within(sheet).findByText('Farol da Barra');
  return sheet;
}

async function press(sheet: HTMLElement, name: string) {
  await act(async () => {
    fireEvent.click(within(sheet).getByRole('button', { name }));
  });
}

describe('ManageHubsSheet', () => {
  it('renames and moves a hub', async () => {
    const backend = demo();
    const updateHub = vi.spyOn(backend, 'updateHub');
    const sheet = await openSheet(backend);

    await press(sheet, 'Edit Farol da Barra');
    expect(within(sheet).getByLabelText('Latitude')).toHaveValue('40.6426');
    fireEvent.change(within(sheet).getByLabelText('Name'), { target: { value: 'Farol Novo' } });
    fireEvent.change(within(sheet).getByLabelText('Latitude'), { target: { value: '40,65' } });
    await press(sheet, 'Save changes');

    expect(updateHub).toHaveBeenCalledWith('h-farol', {
      name: 'Farol Novo',
      latitude: 40.65,
      longitude: -8.7485,
    });
    expect(await within(sheet).findByText('Farol Novo')).toBeVisible();
  });

  it.each([
    ['Name', '', 'Give the hub a name.'],
    ['Latitude', '', 'Enter the latitude as a number, for example 40.6405.'],
    ['Longitude', 'west', 'Enter the longitude as a number, for example -8.6538.'],
  ])('refuses a bad %s before asking the platform', async (label, value, message) => {
    const backend = demo();
    const updateHub = vi.spyOn(backend, 'updateHub');
    const sheet = await openSheet(backend);

    await press(sheet, 'Edit Farol da Barra');
    fireEvent.change(within(sheet).getByLabelText(label), { target: { value } });
    await press(sheet, 'Save changes');

    expect(within(sheet).getByRole('alert')).toHaveTextContent(message);
    expect(within(sheet).getByLabelText(label)).toHaveAttribute('aria-invalid', 'true');
    expect(updateHub).not.toHaveBeenCalled();
  });

  it('explains a name another hub already has', async () => {
    const sheet = await openSheet(demo());

    await press(sheet, 'Edit Farol da Barra');
    fireEvent.change(within(sheet).getByLabelText('Name'), { target: { value: 'Marés Praia' } });
    await press(sheet, 'Save changes');

    expect(await within(sheet).findByRole('alert')).toHaveTextContent(
      'Another hub already has this name.',
    );
  });

  it('closes the form without saving when cancelled', async () => {
    const sheet = await openSheet(demo());

    await press(sheet, 'Edit Farol da Barra');
    await press(sheet, 'Cancel');

    expect(within(sheet).queryByLabelText('Name')).toBeNull();
  });

  it('removes a hub only after it is confirmed', async () => {
    const backend = await demoWithSpareHub();
    const removeHub = vi.spyOn(backend, 'removeHub');
    const sheet = await openSheet(backend);

    await press(sheet, 'Remove Ponte Nova');
    await press(sheet, 'Keep it');
    expect(removeHub).not.toHaveBeenCalled();

    await press(sheet, 'Remove Ponte Nova');
    expect(
      within(sheet).getByText('Remove “Ponte Nova”? Past trips keep their record.'),
    ).toBeVisible();
    await press(sheet, 'Remove hub');

    expect(removeHub).toHaveBeenCalledTimes(1);
    expect(within(sheet).queryByRole('button', { name: 'Edit Ponte Nova' })).toBeNull();
  });

  it.each([
    ['Farol da Barra', 'Move the bikes docked there first.'],
    ['Marés Salinas', 'Move the bikes docked there first.'],
  ])('explains why %s cannot be removed', async (hub, message) => {
    const sheet = await openSheet(demo());

    await press(sheet, `Remove ${hub}`);
    await press(sheet, 'Remove hub');

    expect(await within(sheet).findByRole('alert')).toHaveTextContent(message);
  });
});
