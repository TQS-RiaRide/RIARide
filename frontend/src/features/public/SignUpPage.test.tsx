import { act, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import App from '../../App';
import type { Backend } from '../../backend/Backend';
import { createDemoBackend } from '../../backend/demoBackend';
import { ProblemError } from '../../backend/problem';
import i18n from '../../i18n';
import { fakeAuthClient, renderApp } from '../../testing/renderApp';
import AuthProvider from '../auth/AuthProvider';
import { PERSONAS, type DemoAuthClient } from '../auth/demoAuth';

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.unstubAllGlobals();
  window.localStorage.clear();
});

function fill({ code = 'Q7K4MPRA', email = 'guest@example.test', password = 'long-enough' }) {
  fireEvent.change(screen.getByLabelText('Stay code'), { target: { value: code } });
  fireEvent.change(screen.getByLabelText('Email'), { target: { value: email } });
  fireEvent.change(screen.getByLabelText('Password'), { target: { value: password } });
}

async function submit() {
  await act(async () => {
    fireEvent.click(screen.getByRole('button', { name: 'Create account' }));
  });
}

function refusing(error: unknown): Backend {
  return {
    ...createDemoBackend({ latencyMs: 0 }),
    signUpGuest: () => Promise.reject(error),
  };
}

describe('SignUpPage', () => {
  // Found in the I3 keyboard-only session (RIA-142): the email message was read on every field.
  it('marks every empty field with its own message and focuses the first one', async () => {
    await renderApp({ path: '/sign-up' });

    await submit();

    const code = screen.getByLabelText('Stay code');
    const email = screen.getByLabelText('Email');
    const password = screen.getByLabelText('Password');
    expect(code).toHaveAttribute('aria-invalid', 'true');
    expect(email).toHaveAttribute('aria-invalid', 'true');
    expect(password).toHaveAttribute('aria-invalid', 'true');
    expect(code).toHaveAccessibleDescription(
      'On your key card, e.g. Q7K4MPRA Enter the stay code from the front desk.',
    );
    expect(email).toHaveAccessibleDescription('Enter a valid email address.');
    expect(password).toHaveAccessibleDescription(
      'At least 8 characters. The password needs at least 8 characters.',
    );
    expect(code).toHaveFocus();
  });

  it("clears a field's error once it is edited", async () => {
    await renderApp({ path: '/sign-up' });
    fill({ email: 'not-an-email' });
    await submit();

    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'guest@example.test' } });

    expect(screen.getByLabelText('Email')).not.toHaveAttribute('aria-invalid');
    expect(screen.getByLabelText('Email')).not.toHaveAccessibleDescription();
  });

  it('describes a valid field with its hint only', async () => {
    await renderApp({ path: '/sign-up' });
    fill({ email: 'not-an-email' });

    await submit();

    expect(screen.getByLabelText('Stay code')).toHaveAccessibleDescription(
      'On your key card, e.g. Q7K4MPRA',
    );
    expect(screen.getByLabelText('Password')).toHaveAccessibleDescription('At least 8 characters.');
    expect(screen.getByLabelText('Email')).toHaveFocus();
  });

  it.each([
    [{ email: 'not-an-email' }, 'Email', 'Enter a valid email address.'],
    [{ email: 'ana@example' }, 'Email', 'Enter a valid email address.'],
    [{ email: 'ana@.pt' }, 'Email', 'Enter a valid email address.'],
    [{ email: 'ana@example.' }, 'Email', 'Enter a valid email address.'],
    [{ email: '@example.pt' }, 'Email', 'Enter a valid email address.'],
    [{ email: 'ana silva@example.pt' }, 'Email', 'Enter a valid email address.'],
    [{ password: 'seven77' }, 'Password', 'The password needs at least 8 characters.'],
    [{ code: '   ' }, 'Stay code', 'Enter the stay code from the front desk.'],
  ])('refuses %o before sending anything', async (values, field, message) => {
    const signUpGuest = vi.fn();
    await renderApp({
      path: '/sign-up',
      backend: { ...createDemoBackend({ latencyMs: 0 }), signUpGuest },
    });
    fill(values);

    await submit();

    expect(screen.getByLabelText(field)).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getByLabelText(field)).toHaveAccessibleDescription(
      expect.stringContaining(message),
    );
    expect(screen.getByLabelText(field)).toHaveFocus();
    expect(signUpGuest).not.toHaveBeenCalled();
  });

  it('accepts a password of exactly 8 characters and sends the code in capitals, without hyphens or spaces', async () => {
    const signUpGuest = vi.fn().mockResolvedValue(undefined);
    const { client } = await renderApp({
      path: '/sign-up',
      backend: { ...createDemoBackend({ latencyMs: 0 }), signUpGuest },
    });
    fill({ code: ' q7k4-mpra ', email: ' guest@example.test ', password: '12345678' });

    await submit();

    expect(signUpGuest).toHaveBeenCalledWith({
      email: 'guest@example.test',
      password: '12345678',
      stayCode: 'Q7K4MPRA',
      locale: 'en',
    });
    expect(await screen.findByText('Welcome to RiaRide.')).toBeInTheDocument();
    // The login page opens in the same language, with the new account's email filled in.
    expect(client.login).toHaveBeenCalledWith({ locale: 'en', loginHint: 'guest@example.test' });
  });

  it('signs a new demo guest in as the guest persona', async () => {
    const client: DemoAuthClient = {
      ...fakeAuthClient(false),
      personas: PERSONAS,
      signInAs: vi.fn(),
    };
    await act(async () => {
      render(
        <AuthProvider client={client} loadUser={() => Promise.reject(new Error('None'))}>
          <App backend={createDemoBackend({ latencyMs: 0 })} initialPath="/sign-up" />
        </AuthProvider>,
      );
    });
    fill({});

    await submit();

    expect(client.signInAs).toHaveBeenCalledWith('guest');
    expect(client.login).not.toHaveBeenCalled();
  });

  // BR1: only a guest with an active stay can register.
  it('says the stay code is not valid when the backend does not know it', async () => {
    const { client } = await renderApp({
      path: '/sign-up',
      backend: refusing(
        new ProblemError(422, 'Invalid stay code', 'No active stay has this code.', [
          { name: 'stayCode', reason: null },
        ]),
      ),
    });
    fill({ code: 'ZZZZZZZZ' });

    await submit();

    expect(screen.getByRole('alert')).toHaveTextContent(
      'This stay code is not valid. Check it with the front desk. ' +
        'If you already created an account with this code, log in.',
    );
    expect(screen.getByLabelText('Stay code')).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getByRole('button', { name: 'Create account' })).toBeEnabled();
    expect(client.login).not.toHaveBeenCalled();
  });

  // The real backend names no field when it refuses a code; the code field is marked all the same.
  it('marks the stay code when the backend refuses it without naming a field', async () => {
    await renderApp({
      path: '/sign-up',
      backend: refusing(new ProblemError(422, 'Invalid stay code', 'No active stay.', [])),
    });
    fill({});

    await submit();

    const code = screen.getByLabelText('Stay code');
    expect(code).toHaveAttribute('aria-invalid', 'true');
    expect(code).toHaveAccessibleDescription(
      'On your key card, e.g. Q7K4MPRA This stay code is not valid. Check it with the front desk. ' +
        'If you already created an account with this code, log in.',
    );
    expect(code).toHaveFocus();
  });

  // RIA-51: a code of a stay that has ended is refused with a message of its own.
  it('says the stay has ended when the code belongs to a past stay', async () => {
    await renderApp({
      path: '/sign-up',
      backend: refusing(
        new ProblemError(422, 'Stay already ended', 'The stay of this code has ended.', []),
      ),
    });
    fill({});

    await submit();

    expect(screen.getByRole('alert')).toHaveTextContent(
      'This stay has already ended, so its code no longer works. Ask the front desk.',
    );
  });

  it('asks to check the fields when Keycloak rejects the account details', async () => {
    await renderApp({
      path: '/sign-up',
      backend: refusing(new ProblemError(422, 'Account details rejected', null, [])),
    });
    fill({});

    await submit();

    expect(screen.getByRole('alert')).toHaveTextContent('Check the fields and try again.');
  });

  it('says an account already exists for a taken email', async () => {
    await renderApp({
      path: '/sign-up',
      backend: refusing(new ProblemError(409, 'Conflict', null, [])),
    });
    fill({});

    await submit();

    expect(screen.getByRole('alert')).toHaveTextContent(
      'There is already an account with this email. Log in instead.',
    );
  });

  it('marks the field a 400 names', async () => {
    await renderApp({
      path: '/sign-up',
      backend: refusing(
        new ProblemError(400, 'Bad request', null, [
          { name: 'password', reason: null },
          { name: 'other', reason: null },
        ]),
      ),
    });
    fill({});

    await submit();

    expect(screen.getByRole('alert')).toHaveTextContent(
      'The password needs at least 8 characters.',
    );
    expect(screen.getByLabelText('Password')).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getByLabelText('Email')).not.toHaveAttribute('aria-invalid');
  });

  it('asks to check the fields when a 400 names none', async () => {
    await renderApp({
      path: '/sign-up',
      backend: refusing(new ProblemError(400, 'Bad request', null, [])),
    });
    fill({});

    await submit();

    expect(screen.getByRole('alert')).toHaveTextContent('Check the fields and try again.');
  });

  it('offers to log in instead', async () => {
    const { client } = await renderApp({ path: '/sign-up' });

    fireEvent.click(screen.getByRole('button', { name: 'Log in' }));

    expect(client.login).toHaveBeenCalledWith({ locale: 'en' });
  });

  it('sends a user who is already signed in to their workspace', async () => {
    await renderApp({ path: '/sign-up', user: 'guest' });

    expect(await screen.findByRole('navigation', { name: 'Main' })).toBeInTheDocument();
    expect(screen.queryByLabelText('Stay code')).not.toBeInTheDocument();
  });

  // BR1, RIA-1141: the code cannot be used before the check-in day, and the guest is told which.
  it('names the check-in day of a stay that has not started', async () => {
    await renderApp({
      path: '/sign-up',
      backend: refusing(
        new ProblemError(422, 'Stay not started', null, [], { checkIn: '2026-12-30' }),
      ),
    });
    fill({});

    await submit();

    expect(screen.getByRole('alert')).toHaveTextContent(
      'Your stay starts on Wed, Dec 30. You can create your account from that day.',
    );
    expect(screen.getByLabelText('Stay code')).toHaveAttribute('aria-invalid', 'true');
  });
});
