// Earlier versions kept hubs, bikes and the pass in localStorage, under this key per user, until
// the API could list them (RIA-1106 removed that). Logout removes what they left behind.
export const LEGACY_REGISTRY_KEY = 'riaride.registry.v1';

function safeStorage(): Storage | undefined {
  try {
    return typeof window === 'undefined' ? undefined : window.localStorage;
  } catch {
    return undefined;
  }
}

/** Removes from this browser what earlier versions kept for any user; called on logout. */
export function forgetLocalData(
  storage: Pick<Storage, 'key' | 'length' | 'removeItem'> | undefined = safeStorage(),
): void {
  if (!storage) return;
  try {
    const keys = Array.from({ length: storage.length }, (_, i) => storage.key(i));
    keys
      .filter((key): key is string => key?.startsWith(`${LEGACY_REGISTRY_KEY}:`) ?? false)
      .forEach((key) => {
        storage.removeItem(key);
      });
  } catch {
    // Storage the browser refuses to touch holds nothing of ours to clear.
  }
}
