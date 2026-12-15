/** A hub's position, as the map needs it. */
export interface HubPosition {
  id: string;
  latitude: number;
  longitude: number;
}

export interface HubPlace {
  id: string;
  /** Centre of the hub's card. */
  x: number;
  y: number;
  /** Where the hub really is on the map; a line joins it to the card. */
  anchor: { x: number; y: number };
}

export interface HubLayout {
  width: number;
  height: number;
  places: HubPlace[];
}

// The map is drawn in these units and scaled to the screen.
export const MAP_WIDTH = 480;
export const MAP_HEIGHT = 360;
export const CARD_WIDTH = 150;
export const CARD_HEIGHT = 64;

function project(value: number, min: number, max: number, from: number, to: number): number {
  return max === min ? (from + to) / 2 : from + ((value - min) / (max - min)) * (to - from);
}

/**
 * Lays the hubs out on a schematic map: north at the top, east on the right. Each hub goes to the
 * free cell of a grid nearest to its real position, so cards never overlap; the map grows taller
 * when there are more hubs than cells. The order of `hubs` is kept (it is the keyboard order).
 */
export function layoutHubs(hubs: readonly HubPosition[]): HubLayout {
  const columns = Math.floor(MAP_WIDTH / CARD_WIDTH);
  const rows = Math.max(Math.floor(MAP_HEIGHT / CARD_HEIGHT), Math.ceil(hubs.length / columns));
  const height = Math.max(MAP_HEIGHT, rows * CARD_HEIGHT);
  const left = (MAP_WIDTH - columns * CARD_WIDTH) / 2;
  const top = (height - rows * CARD_HEIGHT) / 2;
  const cells = Array.from({ length: columns * rows }, (_, index) => ({
    x: left + (index % columns) * CARD_WIDTH + CARD_WIDTH / 2,
    y: top + Math.floor(index / columns) * CARD_HEIGHT + CARD_HEIGHT / 2,
    taken: false,
  }));

  const latitudes = hubs.map((hub) => hub.latitude);
  const longitudes = hubs.map((hub) => hub.longitude);
  const [south, north] = [Math.min(...latitudes), Math.max(...latitudes)];
  const [west, east] = [Math.min(...longitudes), Math.max(...longitudes)];

  const places = hubs.map((hub) => {
    const anchor = {
      x: project(hub.longitude, west, east, CARD_WIDTH / 2, MAP_WIDTH - CARD_WIDTH / 2),
      y: project(hub.latitude, north, south, CARD_HEIGHT / 2, height - CARD_HEIGHT / 2),
    };
    let best = cells[0];
    let bestDistance = Infinity;
    for (const cell of cells) {
      const distance = Math.hypot(cell.x - anchor.x, cell.y - anchor.y);
      if (!cell.taken && distance < bestDistance) {
        best = cell;
        bestDistance = distance;
      }
    }
    best.taken = true;
    return { id: hub.id, x: best.x, y: best.y, anchor };
  });

  return { width: MAP_WIDTH, height, places };
}
