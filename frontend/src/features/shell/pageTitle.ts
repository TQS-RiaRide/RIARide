import type { UIMatch } from 'react-router';

/** The translation key ("namespace:key") of a route's page title, kept in the route's handle. */
export interface TitleHandle {
  title: string;
}

export function title(key: string): TitleHandle {
  return { title: key };
}

/** The title key of the deepest matched route that has one. */
export function titleKeyOf(matches: readonly UIMatch[]): string | undefined {
  for (let i = matches.length - 1; i >= 0; i -= 1) {
    const handle = matches[i].handle as Partial<TitleHandle> | undefined;
    if (handle?.title) return handle.title;
  }
  return undefined;
}

export const APP_NAME = 'RiaRide';
