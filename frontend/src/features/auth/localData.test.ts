import { afterEach, describe, expect, it } from 'vitest';
import { requirement } from '../../test/xray';
import { LEGACY_REGISTRY_KEY, forgetLocalData } from './localData';

describe('forgetLocalData', () => {
  requirement('RIA-86');

  afterEach(() => {
    window.localStorage.clear();
  });

  it('removes what earlier versions kept for every user and keeps other keys', () => {
    window.localStorage.setItem(`${LEGACY_REGISTRY_KEY}:guest-a`, '{"pass":null}');
    window.localStorage.setItem(`${LEGACY_REGISTRY_KEY}:guest-b`, '{"pass":null}');
    window.localStorage.setItem('riaride.language', 'pt');

    forgetLocalData();

    expect(window.localStorage.getItem(`${LEGACY_REGISTRY_KEY}:guest-a`)).toBeNull();
    expect(window.localStorage.getItem(`${LEGACY_REGISTRY_KEY}:guest-b`)).toBeNull();
    expect(window.localStorage.getItem('riaride.language')).toBe('pt');
  });

  it('does nothing when there is no storage', () => {
    expect(() => {
      forgetLocalData(undefined);
    }).not.toThrow();
  });

  it('does nothing when the storage refuses to be read', () => {
    const refusing = {
      get length(): number {
        throw new Error('denied');
      },
      key: () => null,
      removeItem: () => undefined,
    };

    expect(() => {
      forgetLocalData(refusing);
    }).not.toThrow();
  });
});
