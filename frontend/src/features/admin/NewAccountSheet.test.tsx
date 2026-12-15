import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { toast } from 'sonner';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { ProblemError } from '../../backend/problem';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import { renderApp } from '../../testing/renderApp';

// An admin creates an account for staff or a hotel manager (RIA-1148) and is shown its temporary
// password once.

const PASSWORD = 'Xk7pQ2mN9rT4vW6yZ8aB';

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  toast.dismiss();
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

function backendWith(createAccount: Backend['createAccount']): Backend {
  return { ...createDemoBackend({ latencyMs: 0 }), createAccount };
}

function created() {
  return vi.fn<Backend['createAccount']>((request) =>
    Promise.resolve({
      account: {
        id: 'new-1',
        username: request.email,
        name: `${request.firstName} ${request.lastName}`,
        email: request.email,
        active: true,
        roles: [request.role],
      },
      temporaryPassword: PASSWORD,
    }),
  );
}

async function openSheet(backend?: Backend) {
  await renderApp({ path: '/admin', user: 'admin', backend });
  await screen.findByRole('table', { name: 'Accounts' });
  await act(async () => {
    fireEvent.click(screen.getByRole('button', { name: 'New account' }));
  });
  return screen.findByRole('dialog', { name: 'New account' });
}

async function fill(sheet: HTMLElement, values: Record<string, string>) {
  await act(async () => {
    for (const [label, value] of Object.entries(values)) {
      fireEvent.change(within(sheet).getByLabelText(label), { target: { value } });
    }
  });
}

async function submit(sheet: HTMLElement) {
  await act(async () => {
    fireEvent.click(within(sheet).getByRole('button', { name: 'Create account' }));
  });
}

const NUNO = { 'First name': 'Nuno', 'Last name': 'Faria', Email: 'nuno@rodaleve.test' };

describe('NewAccountSheet', () => {
  requirement('RIA-1148');

  it('creates a technician account and shows its temporary password', async () => {
    const createAccount = created();
    const sheet = await openSheet(backendWith(createAccount));
    await fill(sheet, { ...NUNO, Role: 'TECHNICIAN' });

    await submit(sheet);

    expect(createAccount).toHaveBeenCalledWith({
      firstName: 'Nuno',
      lastName: 'Faria',
      email: 'nuno@rodaleve.test',
      role: 'TECHNICIAN',
    });
    expect(await within(sheet).findByText(PASSWORD)).toBeInTheDocument();
    expect(within(sheet).getByText(/shown only once/)).toBeInTheDocument();
  });

  it('sends the hotel of a hotel manager', async () => {
    const createAccount = created();
    const sheet = await openSheet(backendWith(createAccount));
    await fill(sheet, { ...NUNO, Role: 'HOTEL_MANAGER' });
    await fill(sheet, { Hotel: '00000000-0000-0000-0000-000000000002' });

    await submit(sheet);

    expect(createAccount).toHaveBeenCalledWith(
      expect.objectContaining({
        role: 'HOTEL_MANAGER',
        hotelId: '00000000-0000-0000-0000-000000000002',
      }),
    );
  });

  it('offers no admin role and asks for a hotel only for a hotel manager', async () => {
    const sheet = await openSheet();

    const roles = within(within(sheet).getByLabelText('Role'))
      .getAllByRole('option')
      .map((option) => option.textContent);

    expect(roles).toEqual(['Operator', 'Technician', 'Hotel manager']);
    expect(within(sheet).queryByLabelText('Hotel')).not.toBeInTheDocument();
  });

  it('does not show the password again once closed', async () => {
    const sheet = await openSheet(backendWith(created()));
    await fill(sheet, NUNO);
    await submit(sheet);
    await within(sheet).findByText(PASSWORD);

    await act(async () => {
      fireEvent.click(within(sheet).getByRole('button', { name: 'Done' }));
    });
    await waitFor(() => expect(screen.queryByText(PASSWORD)).not.toBeInTheDocument());
    // The closing drawer keeps the page aria-hidden in jsdom, which runs no animation.
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: 'New account', hidden: true }));
    });

    const again = await screen.findByRole('dialog', { name: 'New account' });
    expect(within(again).getByLabelText('First name')).toHaveValue('');
    expect(screen.queryByText(PASSWORD)).not.toBeInTheDocument();
  });

  it('says when the email already has an account', async () => {
    const sheet = await openSheet(
      backendWith(() =>
        Promise.reject(new ProblemError(409, 'Email already registered', null, [])),
      ),
    );
    await fill(sheet, NUNO);

    await submit(sheet);

    expect(await within(sheet).findByRole('alert')).toHaveTextContent(
      'An account with this email already exists.',
    );
  });

  it('asks for the missing details before calling the platform', async () => {
    const createAccount = created();
    const sheet = await openSheet(backendWith(createAccount));

    expect(within(sheet).getByRole('button', { name: 'Create account' })).toBeDisabled();
    expect(createAccount).not.toHaveBeenCalled();
  });
});
