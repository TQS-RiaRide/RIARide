import { expect, test } from '@playwright/test';
import { FakeBikes } from '../support/bikes';
import { APP_URL } from '../support/env';
import { stationWithBikes } from '../support/trips';

// Public GBFS v3.0 feed exposed at /api/v1/gbfs/* (RIA-1116). No authentication is required.
// Checks the discovery document, metadata feeds, and that a freshly registered hub with a docked
// bike appears in both station_information and station_status.
const STORY = { type: 'requirements', description: 'RIA-1116' };

interface GbfsFeed {
  version: string;
  data: Record<string, unknown>;
}

interface GbfsDiscovery extends GbfsFeed {
  data: {
    feeds: { name: string; url: string }[];
  };
}

interface StationInformation extends GbfsFeed {
  data: {
    stations: { station_id: string; name: { text: string }[]; capacity: number }[];
  };
}

interface StationStatus extends GbfsFeed {
  data: {
    stations: {
      station_id: string;
      num_vehicles_available: number;
      num_docks_available: number;
    }[];
  };
}

async function fetchJson<T>(path: string): Promise<T> {
  const response = await fetch(`${APP_URL}${path}`, {
    headers: { Accept: 'application/json' },
  });
  expect(response.status, `${path} status`).toBe(200);
  return (await response.json()) as T;
}

test.describe('Public GBFS v3.0 feed @RIA-1116', { annotation: STORY }, () => {
  let bikes: FakeBikes;

  test.beforeAll(async () => {
    bikes = await FakeBikes.connect();
  });

  test.afterAll(async () => {
    await bikes.disconnect();
  });

  test('serves discovery and metadata feeds without authentication', async () => {
    const discovery = await fetchJson<GbfsDiscovery>('/api/v1/gbfs/gbfs.json');
    expect(discovery.version).toBe('3.0');
    const names = discovery.data.feeds.map((feed) => feed.name);
    expect(names).toEqual(
      expect.arrayContaining([
        'system_information',
        'vehicle_types',
        'station_information',
        'station_status',
      ]),
    );

    const system = await fetchJson<GbfsFeed>('/api/v1/gbfs/system_information.json');
    expect(system.version).toBe('3.0');

    const vehicleTypes = await fetchJson<GbfsFeed>('/api/v1/gbfs/vehicle_types.json');
    expect(vehicleTypes.version).toBe('3.0');
  });

  test('reflects a newly registered hub and docked bike in station feeds', async () => {
    const station = await stationWithBikes(bikes, 5, [80, 10]);

    const info = await fetchJson<StationInformation>('/api/v1/gbfs/station_information.json');
    const infoEntry = info.data.stations.find((item) => item.station_id === station.hub.id);
    expect(infoEntry).toBeDefined();
    expect(infoEntry?.capacity).toBe(5);
    expect(infoEntry?.name.map((n) => n.text)).toContain(station.hub.name);

    const status = await fetchJson<StationStatus>('/api/v1/gbfs/station_status.json');
    const statusEntry = status.data.stations.find((item) => item.station_id === station.hub.id);
    expect(statusEntry).toBeDefined();
    expect(statusEntry?.num_docks_available).toBe(3);
    expect(statusEntry?.num_vehicles_available).toBe(1);
  });
});
