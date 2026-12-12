import { expect, type Locator, type Page } from '@playwright/test';
import { tokenFor } from './api';
import { FakeBikes } from './bikes';
import { MANAGER_PRAIA, OPERATOR } from './env';
import {
  HOTELS,
  buyPass,
  guestToken,
  guestWithStay,
  newHub,
  registerBike,
  startTrip,
  trip,
  unique,
  uniqueBikeCode,
  vehiclesAt,
  type Guest,
  type Hub,
  type Pass,
  type PassType,
  type Trip,
} from './guests';

// Arrange steps shared by the trip specs (RIA-54, RIA-55, RIA-87, RIA-118): a guest with a pass,
// a hub with bikes the tests answer for over MQTT (support/bikes.ts), and trips in progress.

export interface Rider {
  guest: Guest;
  token: string;
  pass: Pass;
}

export async function riderWithPass(passType: PassType = 'STAY'): Promise<Rider> {
  const guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
  const token = await guestToken(guest);
  const pass = await buyPass(token, passType);
  return { guest, token, pass };
}

export interface Station {
  hub: Hub;
  codes: string[];
}

/** A hub of the run with docked bikes at the given batteries, reported over MQTT. */
export async function stationWithBikes(
  bikes: FakeBikes,
  capacity: number,
  batteries: number[],
  position?: { latitude: number; longitude: number },
): Promise<Station> {
  const operator = await tokenFor(OPERATOR);
  const hub = await newHub(operator, unique('E2E station'), capacity, position);
  const codes: string[] = [];
  for (const battery of batteries) {
    const { code } = await registerBike(operator, hub.id, uniqueBikeCode());
    await bikes.dock(code, hub.id, battery);
    codes.push(code);
  }
  await expect
    .poll(async () => (await vehiclesAt(operator, hub.id)).filter((v) => v.bookable).length)
    .toBe(batteries.filter((b) => b >= 20).length);
  return { hub, codes };
}

/** Starts a trip through the API and waits until telemetry confirmed the unlock. */
export async function tripInProgress(rider: Rider, code: string): Promise<Trip> {
  const started = await startTrip(rider.token, code);
  await expect.poll(async () => (await trip(rider.token, started.id)).status).toBe('IN_USE');
  return started;
}

/** The pass card of the guest home, named after the pass status ("Not started", "Active"…). */
export function passCard(page: Page): Locator {
  return page.getByRole('region').filter({ hasText: 'Deposit, refunded at the end' });
}

/** Unlocks the bike from its hub's list and waits until telemetry confirmed it. */
export async function rideInUi(page: Page, hub: Hub, code: string): Promise<void> {
  await page.getByRole('tab', { name: new RegExp(`^${hub.name}`) }).click();
  await page.getByRole('button', { name: `Unlock ${code}` }).click();
  await expect(page.getByRole('heading', { level: 1, name: `Riding ${code}` })).toBeVisible();
}

export function endDialog(page: Page): Locator {
  return page.getByRole('dialog', { name: 'End trip' });
}

/** From the trip screen, ends the trip at the hub with a free slot. */
export async function endInUi(page: Page, hub: Hub): Promise<void> {
  await page.getByRole('button', { name: 'End trip' }).click();
  await endDialog(page)
    .getByRole('radio', { name: new RegExp(`^${hub.name} `) })
    .check();
  await endDialog(page)
    .getByRole('button', { name: `End at ${hub.name}` })
    .click();
  await expect(page.getByText(`Trip ended at ${hub.name}.`)).toBeVisible();
}
