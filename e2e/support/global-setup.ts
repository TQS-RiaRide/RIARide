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
  /**
   * The same two for a battery swap (RIA-3822): the battery swap tests run in another worker than
   * the ones closing a ticket, so they must not share a bike with them.
   */
  toSwap: string;
  toSwapList: string;
  /** A bike whose ticket another browser opens, for the operator's list (RIA-95). */
  elsewhere: string;
  hubId: string;
}

// Creates this run's bikes once: an available one to open a ticket for, a retired one, which can
// never get a ticket, two whose tickets a technician closes (RIA-94), two for a battery swap
// (RIA-3822), and one whose ticket is opened through the API, for the operator's list (RIA-95).
export default async function globalSetup(): Promise<void> {
  const run = Date.now().toString(36).toUpperCase();
  const token = await tokenFor(OPERATOR);
  const [available, retired, toRepair, toList, toSwap, toSwapList, elsewhere] = await hubWithBikes(
    token,
    run,
    [
      `E2E-${run}-A`,
      `E2E-${run}-R`,
      `E2E-${run}-C`,
      `E2E-${run}-L`,
      `E2E-${run}-S`,
      `E2E-${run}-W`,
      `E2E-${run}-O`,
    ],
  );
  await retire(token, retired);
  const data: TestData = {
    available: available.code,
    retired: retired.code,
    toRepair: toRepair.code,
    toList: toList.code,
    toSwap: toSwap.code,
    toSwapList: toSwapList.code,
    elsewhere: elsewhere.code,
    hubId: available.hubId,
  };
  await mkdir('.auth', { recursive: true });
  await writeFile(DATA_FILE, JSON.stringify(data));
}
