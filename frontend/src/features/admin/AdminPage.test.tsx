import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { toast } from 'sonner';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { ProblemError } from '../../backend/problem';
import i18n from '../../i18n';
import { renderApp } from '../../testing/renderApp';

// An admin manages accounts and roles (RIA-113): gives or takes away the staff roles, and
// deactivates or reactivates accounts, but never locks themself out.

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  toast.dismiss();
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

async function openAccounts(backend?: Backend) {
  await renderApp({ path: '/admin', user: 'admin', backend });
  return screen.findByRole('table', { name: 'Accounts' });
}

async function rowOf(name: string) {
  const table = await screen.findByRole('table', { name: 'Accounts' });
  const cell = await within(table).findByText(name);
  const row = cell.closest('tr');
  if (!row) throw new Error(`No row for ${name}`);
  return row;
}

describe('AdminPage', () => {
  it('lists the accounts with their staff roles', async () => {
    await openAccounts();

    const rui = await rowOf('Rui Matos');
    expect(within(rui).getByRole('checkbox', { name: 'Operator' })).toBeChecked();
    expect(within(rui).getByRole('checkbox', { name: 'Technician' })).not.toBeChecked();
    expect(within(rui).getByRole('checkbox', { name: 'Admin' })).not.toBeChecked();
    expect(within(rui).getByText('Active')).toBeInTheDocument();
  });

  it('shows the roles that are not given here without a control', async () => {
    await openAccounts();

    const ana = await rowOf('Ana Ribeiro');
    expect(within(ana).getByText('Hotel manager')).toBeInTheDocument();
    expect(within(ana).queryByRole('checkbox', { name: 'Hotel manager' })).not.toBeInTheDocument();
  });

  it('gives the technician role and says it applies at the next login', async () => {
    await openAccounts();
    const rui = await rowOf('Rui Matos');

    await act(async () => {
      fireEvent.click(within(rui).getByRole('checkbox', { name: 'Technician' }));
    });

    await waitFor(() =>
      expect(within(rui).getByRole('checkbox', { name: 'Technician' })).toBeChecked(),
    );
    expect(
      await screen.findByText('Roles of Rui Matos saved. They apply at their next login.'),
    ).toBeInTheDocument();
  });

  it('does not let the admin remove their own admin role or deactivate themself', async () => {
    await openAccounts();

    const self = await rowOf('Ana Teixeira');
    expect(within(self).getByRole('checkbox', { name: 'Admin' })).toBeDisabled();
    expect(within(self).queryByRole('button', { name: 'Deactivate' })).not.toBeInTheDocument();
    expect(within(self).getByText('You')).toBeInTheDocument();
  });

  it('deactivates an account after a confirmation, and reactivates it', async () => {
    await openAccounts();
    const rui = await rowOf('Rui Matos');

    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Deactivate' }));
    });
    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Confirm deactivation' }));
    });

    expect(await within(rui).findByText('Deactivated')).toBeInTheDocument();

    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Reactivate' }));
    });

    expect(await within(rui).findByText('Active')).toBeInTheDocument();
  });

  it('cancels a deactivation', async () => {
    await openAccounts();
    const rui = await rowOf('Rui Matos');

    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Deactivate' }));
    });
    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Cancel' }));
    });

    expect(within(rui).getByText('Active')).toBeInTheDocument();
    expect(within(rui).getByRole('button', { name: 'Deactivate' })).toBeInTheDocument();
  });

  it('keeps the keyboard focus in the row while a deactivation is confirmed', async () => {
    await openAccounts();
    const rui = await rowOf('Rui Matos');

    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Deactivate' }));
    });

    expect(within(rui).getByRole('button', { name: 'Confirm deactivation' })).toHaveFocus();

    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Confirm deactivation' }));
    });

    await waitFor(() =>
      expect(within(rui).getByRole('button', { name: 'Reactivate' })).toHaveFocus(),
    );
  });

  it('returns the focus to the deactivate button when a deactivation fails', async () => {
    const backend: Backend = {
      ...createDemoBackend(),
      changeAccountStatus: () =>
        Promise.reject(new ProblemError(503, 'Accounts unavailable', null, [])),
    };
    await openAccounts(backend);
    const rui = await rowOf('Rui Matos');
    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Deactivate' }));
    });

    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Confirm deactivation' }));
    });

    await waitFor(() =>
      expect(within(rui).getByRole('button', { name: 'Deactivate' })).toHaveFocus(),
    );
    expect(within(rui).getByText('Active')).toBeInTheDocument();
  });

  it('returns the focus to the deactivate button when a deactivation is cancelled', async () => {
    await openAccounts();
    const rui = await rowOf('Rui Matos');

    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Deactivate' }));
    });
    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Cancel' }));
    });

    expect(within(rui).getByRole('button', { name: 'Deactivate' })).toHaveFocus();
  });

  it('finds accounts by name', async () => {
    const table = await openAccounts();

    await act(async () => {
      fireEvent.change(screen.getByRole('searchbox', { name: 'Search accounts' }), {
        target: { value: 'sara' },
      });
    });

    await waitFor(() => expect(within(table).queryByText('Rui Matos')).not.toBeInTheDocument());
    expect(within(table).getByText('Sara Lopes')).toBeInTheDocument();
  });

  it('says so when no account matches', async () => {
    await openAccounts();

    await act(async () => {
      fireEvent.change(screen.getByRole('searchbox', { name: 'Search accounts' }), {
        target: { value: 'nobody at all' },
      });
    });

    expect(await screen.findByText('No account matches this search')).toBeInTheDocument();
  });

  it('explains a refused change', async () => {
    const demo = createDemoBackend({ latencyMs: 0 });
    const backend: Backend = {
      ...demo,
      changeAccountRoles: () =>
        Promise.reject(new ProblemError(409, 'Admin self-lockout', null, [])),
    };
    await openAccounts(backend);
    const rui = await rowOf('Rui Matos');

    await act(async () => {
      fireEvent.click(within(rui).getByRole('checkbox', { name: 'Admin' }));
    });

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'An admin cannot remove their own admin role or deactivate their own account.',
    );
  });

  it('says when the accounts cannot be read', async () => {
    const demo = createDemoBackend({ latencyMs: 0 });
    const backend: Backend = {
      ...demo,
      accounts: () => Promise.reject(new ProblemError(503, 'Accounts unavailable', null, [])),
    };
    await renderApp({ path: '/admin', user: 'admin', backend });

    expect(await screen.findByText('Accounts cannot be read right now')).toBeInTheDocument();
  });

  it('is not part of an operator role', async () => {
    await renderApp({ path: '/admin', user: 'operator' });

    expect(screen.getByText('This area is not part of your role')).toBeInTheDocument();
    expect(screen.queryByRole('table', { name: 'Accounts' })).not.toBeInTheDocument();
  });
});
