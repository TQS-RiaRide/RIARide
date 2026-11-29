import { act, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { fakeAuthClient } from '../../testing/renderApp';
import AuthProvider from './AuthProvider';
import { useAuth } from './useAuth';
import { requirement } from '../../test/xray';

function LogoutButton() {
  const { logout } = useAuth();
  return (
    <button type="button" onClick={logout}>
      Log out
    </button>
  );
}

describe('AuthProvider logout', () => {
  requirement('RIA-86');

  it('forgets what this browser kept before ending the session', async () => {
    const client = fakeAuthClient(false);
    const order: string[] = [];
    const forgetLocalData = vi.fn(() => order.push('forget'));
    vi.mocked(client.logout).mockImplementation(() => {
      order.push('logout');
      return Promise.resolve();
    });
    await act(async () => {
      render(
        <AuthProvider client={client} forgetLocalData={forgetLocalData}>
          <LogoutButton />
        </AuthProvider>,
      );
    });

    await userEvent.click(screen.getByRole('button', { name: 'Log out' }));

    expect(order).toEqual(['forget', 'logout']);
  });
});

// A form that calls the backend (for example, OpenTicketForm) asks the provider for a token at the
// moment it sends, so the identity provider can refresh it first.
describe('AuthProvider token', () => {
  requirement('RIA-92');

  it('hands out the access token of the identity provider when a component asks for it', async () => {
    const client = fakeAuthClient(false);
    vi.mocked(client.getToken).mockResolvedValue('fresh-token');
    let getToken: () => Promise<string> = () => Promise.reject(new Error('not rendered'));
    function TokenReader() {
      getToken = useAuth().getToken;
      return null;
    }
    await act(async () => {
      render(
        <AuthProvider client={client}>
          <TokenReader />
        </AuthProvider>,
      );
    });

    await expect(getToken()).resolves.toBe('fresh-token');
    expect(client.getToken).toHaveBeenCalledOnce();
  });
});
