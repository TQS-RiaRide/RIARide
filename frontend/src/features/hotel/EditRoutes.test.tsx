import { act, fireEvent, screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { ProblemError } from '../../backend/problem';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import { renderApp } from '../../testing/renderApp';

// Editing and deleting a suggested route in the backoffice (RIA-1149). The demo manager runs Marés
// Centro, so only its route can be changed.

requirement('RIA-1149');

const OWN = 'Centro e salinas';
const OTHER = 'Farol ao fim da tarde';

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

function demoWith(overrides: Partial<Backend>): Backend {
  return { ...createDemoBackend({ latencyMs: 0 }), ...overrides };
}

async function panelFor(user: 'manager' | 'admin', backend: Backend) {
  await renderApp({ path: '/hotel?tab=routes', user, backend });
  const panel = await screen.findByRole('region', { name: 'Suggested routes' });
  await within(panel).findAllByRole('option', { name: 'Marés Centro' });
  await within(panel).findByText(OWN);
  return panel;
}

async function press(panel: HTMLElement, name: string) {
  await act(async () => {
    fireEvent.click(within(panel).getByRole('button', { name }));
  });
}

describe('editing a suggested route', () => {
  it('offers a manager only the routes of their hotel', async () => {
    const panel = await panelFor('manager', demoWith({}));

    expect(within(panel).getByRole('button', { name: `Edit route ${OWN}` })).toBeVisible();
    expect(within(panel).queryByRole('button', { name: `Edit route ${OTHER}` })).toBeNull();
    expect(within(panel).queryByRole('button', { name: `Delete route ${OTHER}` })).toBeNull();
  });

  it('offers an admin every route', async () => {
    const panel = await panelFor('admin', demoWith({}));

    expect(within(panel).getByRole('button', { name: `Edit route ${OTHER}` })).toBeVisible();
  });

  it('loads the route into the form and saves the changes', async () => {
    const backend = demoWith({});
    const updateRoute = vi.spyOn(backend, 'updateRoute');
    const panel = await panelFor('manager', backend);

    await press(panel, `Edit route ${OWN}`);
    const name = within(panel).getByRole('textbox', { name: 'Route name' });
    expect(name).toHaveValue(OWN);
    expect(within(panel).getByRole('combobox', { name: 'Stop 2' })).toHaveValue('h-salinas');
    fireEvent.change(name, { target: { value: 'Só o centro' } });
    await press(panel, 'Remove stop 2');
    await press(panel, 'Save changes');

    expect(updateRoute).toHaveBeenCalledWith('r-centro-historico', {
      name: 'Só o centro',
      hubIds: ['h-centro', 'h-historico', 'h-centro'],
    });
    expect(await within(panel).findByRole('status')).toHaveTextContent(
      'Route “Só o centro” saved.',
    );
    expect(within(panel).getByRole('button', { name: 'Publish route' })).toBeVisible();
  });

  it('leaves the route as it was when the edit is cancelled', async () => {
    const backend = demoWith({});
    const updateRoute = vi.spyOn(backend, 'updateRoute');
    const panel = await panelFor('manager', backend);

    await press(panel, `Edit route ${OWN}`);
    await press(panel, 'Cancel');

    expect(within(panel).getByRole('textbox', { name: 'Route name' })).toHaveValue('');
    expect(updateRoute).not.toHaveBeenCalled();
  });

  it('deletes a route only after it is confirmed', async () => {
    const backend = demoWith({});
    const deleteRoute = vi.spyOn(backend, 'deleteRoute');
    const panel = await panelFor('manager', backend);

    await press(panel, `Delete route ${OWN}`);
    await press(panel, 'Keep it');
    expect(deleteRoute).not.toHaveBeenCalled();

    await press(panel, `Delete route ${OWN}`);
    expect(within(panel).getByText(`Delete “${OWN}”? Guests will no longer see it.`)).toBeVisible();
    await press(panel, 'Delete route');

    expect(deleteRoute).toHaveBeenCalledWith('r-centro-historico');
    expect(await within(panel).findByText(`Route “${OWN}” deleted.`)).toBeVisible();
    expect(within(panel).queryByRole('button', { name: `Edit route ${OWN}` })).toBeNull();
  });

  it('explains a refused deletion', async () => {
    const panel = await panelFor(
      'manager',
      demoWith({
        deleteRoute: async () => {
          throw new ProblemError(403, 'Hotel not managed', null, []);
        },
      }),
    );

    await press(panel, `Delete route ${OWN}`);
    await press(panel, 'Delete route');

    expect(await within(panel).findByRole('alert')).toHaveTextContent(
      'You can only change the routes of the hotel you manage.',
    );
  });
});
