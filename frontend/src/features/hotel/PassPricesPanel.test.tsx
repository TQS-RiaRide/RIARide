import { act, fireEvent, screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { NetworkError, ProblemError } from '../../backend/problem';
import type { PassPrice, PassType } from '../../backend/types';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import { renderApp } from '../../testing/renderApp';

// Setting the base pass prices in the backoffice (RIA-121): one price per pass type for the three
// hotels (BR3). New purchases use it; a pass already bought keeps its own.

requirement('RIA-121');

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

async function pricesPanel() {
  const panel = await screen.findByRole('region', { name: 'Base prices of the passes' });
  await within(panel).findByRole('textbox', { name: 'Price of the 1-day pass (€)' });
  return panel;
}

async function setPrice(panel: HTMLElement, pass: string, value: string) {
  const input = within(panel).getByRole('textbox', { name: `Price of the ${pass} (€)` });
  fireEvent.change(input, { target: { value } });
  await act(async () => {
    fireEvent.click(within(panel).getByRole('button', { name: `Save the price of the ${pass}` }));
  });
  return input;
}

describe('the base prices in the backoffice', () => {
  it('shows each price ready to change, and the deposit', async () => {
    await renderApp({ path: '/hotel?tab=settings', user: 'manager' });

    const panel = await pricesPanel();
    expect(within(panel).getByRole('textbox', { name: 'Price of the 1-day pass (€)' })).toHaveValue(
      '10.00',
    );
    expect(within(panel).getByRole('textbox', { name: 'Price of the 3-day pass (€)' })).toHaveValue(
      '25.00',
    );
    expect(within(panel).getByRole('textbox', { name: 'Price of the Stay pass (€)' })).toHaveValue(
      '40.00',
    );
    expect(within(panel).getByText('Deposit (refundable)')).toBeInTheDocument();
    expect(within(panel).getByText('€50.00')).toBeInTheDocument();
  });

  it('saves a new price for every hotel and says passes already bought keep theirs', async () => {
    const changePassPrice = vi.fn(
      async (passType: PassType, priceCents: number): Promise<PassPrice> => ({
        passType,
        priceCents,
        depositCents: 5000,
        currency: 'EUR',
      }),
    );
    await renderApp({
      path: '/hotel?tab=settings',
      user: 'manager',
      backend: demoWith({ changePassPrice }),
    });

    const panel = await pricesPanel();
    await setPrice(panel, '1-day pass', '12');

    expect(changePassPrice).toHaveBeenCalledWith('ONE_DAY', 1200);
    expect(await within(panel).findByRole('status')).toHaveTextContent(
      'The 1-day pass now costs €12.00 at the three hotels. Passes already bought keep their price.',
    );
  });

  it('shows the price the platform saved', async () => {
    await renderApp({ path: '/hotel?tab=settings', user: 'admin' });

    const panel = await pricesPanel();
    await setPrice(panel, '3-day pass', '27.5');

    await within(panel).findByRole('status');
    expect(within(panel).getByRole('textbox', { name: 'Price of the 3-day pass (€)' })).toHaveValue(
      '27.50',
    );
  });

  // Portuguese writes the decimals after a comma.
  it('reads a price written with a decimal comma', async () => {
    const changePassPrice = vi.fn(async (passType: PassType, priceCents: number) => ({
      passType,
      priceCents,
      depositCents: 5000,
      currency: 'EUR',
    }));
    await renderApp({
      path: '/hotel?tab=settings',
      user: 'manager',
      backend: demoWith({ changePassPrice }),
    });

    await setPrice(await pricesPanel(), 'Stay pass', '45,90');

    expect(changePassPrice).toHaveBeenCalledWith('STAY', 4590);
  });

  // Boundaries: 0.01 EUR and 500.00 EUR are the limits the platform accepts.
  it.each(['0', '0.00', '500.01', '', 'twelve', '12.345', '-5'])(
    'refuses %j before asking the platform',
    async (value) => {
      const changePassPrice = vi.fn();
      await renderApp({
        path: '/hotel?tab=settings',
        user: 'manager',
        backend: demoWith({ changePassPrice }),
      });

      const panel = await pricesPanel();
      const input = await setPrice(panel, '1-day pass', value);

      expect(within(panel).getByRole('alert')).toHaveTextContent(
        'Enter a price from €0.01 to €500.00.',
      );
      expect(input).toHaveAttribute('aria-invalid', 'true');
      expect(changePassPrice).not.toHaveBeenCalled();
    },
  );

  it.each(['0.01', '500', '500.00'])('accepts %j', async (value) => {
    const changePassPrice = vi.fn(async (passType: PassType, priceCents: number) => ({
      passType,
      priceCents,
      depositCents: 5000,
      currency: 'EUR',
    }));
    await renderApp({
      path: '/hotel?tab=settings',
      user: 'manager',
      backend: demoWith({ changePassPrice }),
    });

    await setPrice(await pricesPanel(), '1-day pass', value);

    expect(changePassPrice).toHaveBeenCalledOnce();
  });

  it.each([
    [new ProblemError(400, 'Invalid pass price', null, []), 'Enter a price from €0.01 to €500.00.'],
    [new ProblemError(403, 'Forbidden', null, []), 'Your account cannot change the prices.'],
    [
      new ProblemError(401, 'Unauthorized', null, []),
      'Your session has ended. Log in again to continue.',
    ],
    [new NetworkError(), 'We could not reach RiaRide. Check your connection and try again.'],
  ])('explains a refused change (%s) and keeps the price', async (error, message) => {
    const backend = demoWith({
      changePassPrice: async () => {
        throw error;
      },
    });
    await renderApp({ path: '/hotel?tab=settings', user: 'manager', backend });

    const panel = await pricesPanel();
    await setPrice(panel, '1-day pass', '12');

    expect(await within(panel).findByRole('alert')).toHaveTextContent(message);
    expect(within(panel).queryByRole('status')).not.toBeInTheDocument();
  });

  // Review of #128: a keyboard user saves with Enter and stays on the field.
  it('keeps the focus on the field after saving with Enter', async () => {
    await renderApp({ path: '/hotel?tab=settings', user: 'manager' });
    const panel = await pricesPanel();
    const input = within(panel).getByRole('textbox', { name: 'Price of the Stay pass (€)' });
    input.focus();
    fireEvent.change(input, { target: { value: '45,5' } });

    await act(async () => {
      fireEvent.submit(input.closest('form') as HTMLFormElement);
    });

    expect(await within(panel).findByRole('status')).toHaveTextContent('€45.50');
    expect(input).toBeInTheDocument();
    expect(input).toHaveFocus();
    expect(input).toHaveValue('45.50');
  });

  it('says the prices could not be loaded', async () => {
    await renderApp({
      path: '/hotel?tab=settings',
      user: 'manager',
      backend: demoWith({ passPrices: vi.fn().mockRejectedValue(new NetworkError()) }),
    });
    const panel = await screen.findByRole('region', { name: 'Base prices of the passes' });

    expect(await within(panel).findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(
      'The prices could not be loaded. Try again in a moment.',
    );
  });
});
