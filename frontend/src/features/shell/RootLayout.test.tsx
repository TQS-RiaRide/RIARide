import { act, fireEvent, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import i18n from '../../i18n';
import { requirement } from '../../test/xray';
import { renderApp } from '../../testing/renderApp';

requirement('RIA-86');

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  window.localStorage.clear();
});

// Found in the I3 keyboard-only session (RIA-142): every page was called "RiaRide", and after a
// route change focus was left on the body, so a screen reader announced nothing (WCAG 2.4.2, 2.4.3).
describe('RootLayout', () => {
  it.each([
    ['/sign-up', undefined, 'Create your account · RiaRide'],
    ['/guest', 'guest', 'Bikes · RiaRide'],
    ['/guest/trips', 'guest', 'Your trips · RiaRide'],
    ['/fleet', 'operator', 'Fleet · RiaRide'],
    ['/no-such-page', undefined, 'There is no page here · RiaRide'],
  ] as const)('names the page at %s', async (path, user, title) => {
    await renderApp({ path, user });

    expect(document.title).toBe(title);
  });

  it('follows the language', async () => {
    await renderApp({ path: '/guest/trips', user: 'guest' });

    await act(async () => {
      await i18n.changeLanguage('pt');
    });

    expect(document.title).toBe('As suas viagens · RiaRide');
  });

  it('moves focus to the new page heading after a route change', async () => {
    await renderApp({ path: '/guest', user: 'guest' });

    await act(async () => {
      fireEvent.click(screen.getByRole('link', { name: 'Trips' }));
    });

    expect(await screen.findByRole('heading', { level: 1, name: 'Your trips' })).toHaveFocus();
  });

  it('leaves focus alone on the first page load', async () => {
    await renderApp({ path: '/guest', user: 'guest' });

    expect(document.body).toHaveFocus();
  });
});
