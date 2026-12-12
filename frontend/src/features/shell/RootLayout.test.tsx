import { act, fireEvent, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import i18n from '../../i18n';
import { routes } from '../../app/routes';
import { titleKeyOf } from './pageTitle';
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

  // A redirect is part of loading the page, not a move the user made.
  it('leaves focus alone when the start page redirects to the workspace', async () => {
    await renderApp({ path: '/', user: 'guest' });

    expect(await screen.findByRole('heading', { level: 1 })).toBeInTheDocument();
    expect(document.body).toHaveFocus();
  });

  it('moves focus on a later link back to the page a redirect opened', async () => {
    await renderApp({ path: '/', user: 'guest' });
    await act(async () => {
      fireEvent.click(await screen.findByRole('link', { name: 'Trips' }));
    });

    await act(async () => {
      fireEvent.click(screen.getByRole('link', { name: 'Bikes' }));
    });

    expect(await screen.findByRole('heading', { level: 1 })).toHaveFocus();
  });

  it('has a translation for every page title in both languages', () => {
    type Route = { handle?: unknown; children?: Route[] };
    const keys = (list: readonly Route[]): string[] =>
      list.flatMap((route) => [
        ...[titleKeyOf([{ handle: route.handle } as never])].filter(
          (key): key is string => key !== undefined,
        ),
        ...keys(route.children ?? []),
      ]);

    const titles = keys(routes as Route[]);

    expect(titles.length).toBeGreaterThan(5);
    for (const language of ['en', 'pt']) {
      expect(titles.filter((key) => !i18n.exists(key, { lng: language }))).toEqual([]);
    }
  });

  it('leaves focus alone on the first page load', async () => {
    await renderApp({ path: '/guest', user: 'guest' });

    expect(document.body).toHaveFocus();
  });
});
