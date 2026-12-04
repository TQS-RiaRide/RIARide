import { mkdir, writeFile } from 'node:fs/promises';
import { hubWithBikes, retire, tokenFor } from './api';
import { OPERATOR } from './env';

export const DATA_FILE = '.auth/data.json';

export interface TestData {
  available: string;
  retired: string;
  /** Bikes for closing a ticket (RIA-94): one closed in a test, one listed for the axe check. */
  toRepair: string;
  toList: string;
  hubId: string;
}

// Creates this run's bikes once: an available one to open a ticket for, a retired one, which can
// never get a ticket, and two whose tickets a technician closes (RIA-94).
export default async function globalSetup(): Promise<void> {
  const run = Date.now().toString(36).toUpperCase();
  const token = await tokenFor(OPERATOR);
  const [available, retired, toRepair, toList] = await hubWithBikes(token, run, [
    `E2E-${run}-A`,
    `E2E-${run}-R`,
    `E2E-${run}-C`,
    `E2E-${run}-L`,
  ]);
  await retire(token, retired);
  const data: TestData = {
    available: available.code,
    retired: retired.code,
    toRepair: toRepair.code,
    toList: toList.code,
    hubId: available.hubId,
  };
  await mkdir('.auth', { recursive: true });
  await writeFile(DATA_FILE, JSON.stringify(data));
}
