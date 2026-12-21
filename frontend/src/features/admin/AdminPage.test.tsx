import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { toast } from 'sonner';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { ProblemError } from '../../backend/problem';
import i18n from '../../i18n';
import type { Account } from '../../backend/types';
import { renderApp } from '../../testing/renderApp';
import { ACCOUNTS_PAGE_SIZE } from './AdminPage';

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
    expect(within(self).queryByRole('button', { name: /^Deactivate / })).not.toBeInTheDocument();
    expect(within(self).getByText('You')).toBeInTheDocument();
  });

  it('deactivates an account after a confirmation, and reactivates it', async () => {
    await openAccounts();
    const rui = await rowOf('Rui Matos');

    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: /^Deactivate / }));
    });
    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Confirm deactivation' }));
    });

    expect(await within(rui).findByText('Deactivated')).toBeInTheDocument();

    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: /^Reactivate / }));
    });

    expect(await within(rui).findByText('Active')).toBeInTheDocument();
  });

  it('cancels a deactivation', async () => {
    await openAccounts();
    const rui = await rowOf('Rui Matos');

    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: /^Deactivate / }));
    });
    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Cancel' }));
    });

    expect(within(rui).getByText('Active')).toBeInTheDocument();
    expect(within(rui).getByRole('button', { name: /^Deactivate / })).toBeInTheDocument();
  });

  it('keeps the keyboard focus in the row while a deactivation is confirmed', async () => {
    await openAccounts();
    const rui = await rowOf('Rui Matos');

    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: /^Deactivate / }));
    });

    expect(within(rui).getByRole('button', { name: 'Confirm deactivation' })).toHaveFocus();

    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Confirm deactivation' }));
    });

    await waitFor(() =>
      expect(within(rui).getByRole('button', { name: /^Reactivate / })).toHaveFocus(),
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
      fireEvent.click(within(rui).getByRole('button', { name: /^Deactivate / }));
    });

    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Confirm deactivation' }));
    });

    await waitFor(() =>
      expect(within(rui).getByRole('button', { name: /^Deactivate / })).toHaveFocus(),
    );
    expect(within(rui).getByText('Active')).toBeInTheDocument();
  });

  it('returns the focus to the deactivate button when a deactivation is cancelled', async () => {
    await openAccounts();
    const rui = await rowOf('Rui Matos');

    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: /^Deactivate / }));
    });
    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Cancel' }));
    });

    expect(within(rui).getByRole('button', { name: /^Deactivate / })).toHaveFocus();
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
    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Confirm giving admin' }));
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

function manyAccounts(count: number): Account[] {
  return Array.from({ length: count }, (_, i) => {
    const n = String(i + 1).padStart(2, '0');
    return {
      id: `acc-${n}`,
      username: `user.${n}`,
      name: `User ${n}`,
      email: `user.${n}@example.test`,
      roles: ['OPERATOR'],
      active: true,
    };
  });
}

describe('AdminPage pagination', () => {
  it('pages accounts and moves between pages', async () => {
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      accounts: () => Promise.resolve(manyAccounts(12)),
    };
    const table = await openAccounts(backend);

    expect(ACCOUNTS_PAGE_SIZE).toBe(10);
    expect(await within(table).findByText('User 01')).toBeInTheDocument();
    expect(within(table).getByText('User 10')).toBeInTheDocument();
    expect(within(table).queryByText('User 11')).not.toBeInTheDocument();

    const nav = screen.getByRole('navigation', { name: 'Accounts, pages' });
    expect(nav).toHaveTextContent('1–10 of 12');

    fireEvent.click(within(nav).getByRole('button', { name: 'Next page' }));

    expect(within(table).getByText('User 11')).toBeInTheDocument();
    expect(within(table).getByText('User 12')).toBeInTheDocument();
    expect(within(table).queryByText('User 01')).not.toBeInTheDocument();
    expect(nav).toHaveTextContent('11–12 of 12');
    expect(within(nav).getByRole('button', { name: 'Next page' })).toBeDisabled();
  });

  it('draws no pagination when accounts fit on one page', async () => {
    const backend: Backend = {
      ...createDemoBackend({ latencyMs: 0 }),
      accounts: () => Promise.resolve(manyAccounts(ACCOUNTS_PAGE_SIZE)),
    };
    const table = await openAccounts(backend);

    expect(await within(table).findByText('User 01')).toBeInTheDocument();
    expect(screen.queryByRole('navigation', { name: 'Accounts, pages' })).not.toBeInTheDocument();
  });

  // RIA-4186: giving the admin role is confirmed, as deactivation is.
  it('asks for a confirmation before giving the admin role, and not when cancelled', async () => {
    const changeAccountRoles = vi.fn();
    const demo = createDemoBackend({ latencyMs: 0 });
    await openAccounts({ ...demo, changeAccountRoles });
    const rui = await rowOf('Rui Matos');

    fireEvent.click(within(rui).getByRole('checkbox', { name: 'Admin' }));
    expect(changeAccountRoles).not.toHaveBeenCalled();
    fireEvent.click(within(rui).getByRole('button', { name: 'Cancel' }));

    expect(changeAccountRoles).not.toHaveBeenCalled();
    expect(within(rui).getByRole('checkbox', { name: 'Admin' })).toHaveFocus();
  });

  it('gives the admin role once the confirmation is pressed', async () => {
    await openAccounts();
    const rui = await rowOf('Rui Matos');

    fireEvent.click(within(rui).getByRole('checkbox', { name: 'Admin' }));
    await act(async () => {
      fireEvent.click(within(rui).getByRole('button', { name: 'Confirm giving admin' }));
    });

    await waitFor(() => expect(within(rui).getByRole('checkbox', { name: 'Admin' })).toBeChecked());
  });

  // RIA-4185: the focus stays on the role box while the role saves, and the buttons name the person.
  it('keeps the focus on the role box while the role is saved', async () => {
    await openAccounts();
    const rui = await rowOf('Rui Matos');
    const box = within(rui).getByRole('checkbox', { name: 'Technician' });
    box.focus();

    fireEvent.click(box);

    expect(box).toHaveFocus();
    await waitFor(() => expect(box).toBeChecked());
    expect(box).toHaveFocus();
  });

  it('names the account in each deactivate button', async () => {
    await openAccounts();

    const rui = await rowOf('Rui Matos');

    expect(within(rui).getByRole('button', { name: 'Deactivate Rui Matos' })).toBeInTheDocument();
  });

  // RIA-4183: a guest is never staff.
  it('does not let a staff role be ticked on a guest account', async () => {
    await openAccounts();
    const sophie = await rowOf('Sophie Laurent');

    for (const name of ['Operator', 'Technician', 'Admin']) {
      expect(within(sophie).getByRole('checkbox', { name })).toBeDisabled();
    }
  });
});
