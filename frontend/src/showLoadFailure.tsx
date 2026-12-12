import type { Root } from 'react-dom/client';
import RouteError from './features/shell/RouteError';

/**
 * Waits for the app to load and, if it cannot, shows the reload screen instead of a blank page.
 *
 * The app is loaded lazily (RIA-1117), so a tab opened before a redeploy asks for chunks that no
 * longer exist. The reload screen is in the main bundle, so it still shows then.
 */
export async function showLoadFailure(target: Root, loading: Promise<void>): Promise<void> {
  try {
    await loading;
  } catch (error: unknown) {
    console.error('The app could not be loaded', error);
    target.render(<RouteError />);
  }
}
