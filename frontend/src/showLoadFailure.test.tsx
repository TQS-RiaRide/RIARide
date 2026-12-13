import { act, screen } from '@testing-library/react';
import { createRoot } from 'react-dom/client';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import i18n from './i18n';
import { showLoadFailure } from './showLoadFailure';

beforeEach(async () => {
  await i18n.changeLanguage('en');
});

afterEach(() => {
  vi.restoreAllMocks();
  document.body.innerHTML = '';
});

// RIA-1117: the app is loaded lazily, so a chunk that cannot be loaded (a tab opened before a
// redeploy) must not leave a blank page.
describe('showLoadFailure', () => {
  it('shows the reload screen when the app cannot be loaded', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    const container = document.body.appendChild(document.createElement('div'));
    const root = createRoot(container);

    await act(() => showLoadFailure(root, Promise.reject(new TypeError('Failed to fetch'))));

    expect(screen.getByText('This screen stopped working')).toBeVisible();
    expect(screen.getByRole('button', { name: 'Reload' })).toBeVisible();
    expect(console.error).toHaveBeenCalled();
  });

  it('leaves the page alone when the app loads', async () => {
    const container = document.body.appendChild(document.createElement('div'));
    const root = createRoot(container);

    await act(() => showLoadFailure(root, Promise.resolve()));

    expect(container).toBeEmptyDOMElement();
  });
});
