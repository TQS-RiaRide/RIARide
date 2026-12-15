import { describe, expect, it } from 'vitest';
import { requirement } from '../../test/xray';
import { CARD_HEIGHT, CARD_WIDTH, MAP_HEIGHT, MAP_WIDTH, layoutHubs } from './layout';

requirement('RIA-1150');

const hub = (id: string, latitude: number, longitude: number) => ({ id, latitude, longitude });

function expectNoOverlap(places: ReturnType<typeof layoutHubs>['places']) {
  places.forEach((a, index) => {
    for (const b of places.slice(index + 1)) {
      expect(Math.abs(a.x - b.x) >= CARD_WIDTH || Math.abs(a.y - b.y) >= CARD_HEIGHT).toBe(true);
    }
  });
}

describe('layoutHubs', () => {
  it('draws north at the top and east on the right', () => {
    const { places } = layoutHubs([hub('south-west', 40.0, -8.8), hub('north-east', 40.1, -8.6)]);

    const [southWest, northEast] = places;
    expect(southWest?.anchor.x).toBeLessThan(northEast?.anchor.x ?? 0);
    expect(southWest?.anchor.y).toBeGreaterThan(northEast?.anchor.y ?? Infinity);
  });

  it('keeps the hubs in the order given, which is the keyboard order', () => {
    const { places } = layoutHubs([hub('b', 40.1, -8.6), hub('a', 40.0, -8.8)]);

    expect(places.map((p) => p.id)).toEqual(['b', 'a']);
  });

  it('puts a single hub in the middle', () => {
    const { places, width, height } = layoutHubs([hub('only', 40.0, -8.6)]);

    expect(places[0]).toMatchObject({ x: width / 2, y: height / 2 });
  });

  it('separates hubs at the same coordinates and grows the map to hold them', () => {
    const many = Array.from({ length: 30 }, (_, i) => hub(`h-${i}`, 40.0, -8.6));

    const { places, width, height } = layoutHubs(many);

    expectNoOverlap(places);
    expect(width).toBe(MAP_WIDTH);
    expect(height).toBeGreaterThan(MAP_HEIGHT);
    for (const place of places) {
      expect(place.x - CARD_WIDTH / 2).toBeGreaterThanOrEqual(0);
      expect(place.x + CARD_WIDTH / 2).toBeLessThanOrEqual(width);
      expect(place.y + CARD_HEIGHT / 2).toBeLessThanOrEqual(height);
    }
  });

  it('draws an empty map when there are no hubs', () => {
    expect(layoutHubs([])).toEqual({ width: MAP_WIDTH, height: MAP_HEIGHT, places: [] });
  });
});
