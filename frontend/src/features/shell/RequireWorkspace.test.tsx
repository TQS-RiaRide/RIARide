import { screen } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import i18n from '../../i18n';
import { renderApp } from '../../testing/renderApp';

// The frame refuses a screen outside the user's workspaces, and sends a visitor to the start page.

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

describe('RequireWorkspace', () => {
  it('tells a guest that the fleet area is not part of their role', async () => {
    await renderApp({ path: '/fleet', user: 'guest' });

    expect(screen.getByText('This area is not part of your role')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Back to my area' })).toBeInTheDocument();
  });

  it('tells an operator that the account administration is not part of their role', async () => {
    await renderApp({ path: '/admin', user: 'operator' });

    expect(screen.getByText('This area is not part of your role')).toBeInTheDocument();
  });

  it('does not show a protected area to a visitor who is not signed in', async () => {
    await renderApp({ path: '/fleet' });

    expect(screen.queryByText('This area is not part of your role')).not.toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Fleet' })).not.toBeInTheDocument();
  });
});
