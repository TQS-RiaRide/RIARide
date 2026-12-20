import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { describe, it } from 'node:test';
import { fileURLToPath } from 'node:url';
import Ajv2020 from 'ajv/dist/2020.js';
import addFormats from 'ajv-formats';
import { buildFaultPayload, buildTelemetryPayload, type FaultCode } from './bikes.ts';

// Contract tests for the MQTT payloads FakeBikes publishes (contracts/mqtt/).
const HERE = dirname(fileURLToPath(import.meta.url));
const CONTRACTS = resolve(HERE, '../../contracts/mqtt');

function loadSchema(name: string): Record<string, unknown> {
  return JSON.parse(readFileSync(resolve(CONTRACTS, name), 'utf8')) as Record<string, unknown>;
}

const ajv = new Ajv2020({ allErrors: true, strict: true });
addFormats(ajv);

const validateTelemetry = ajv.compile(loadSchema('telemetry.schema.json'));
const validateFault = ajv.compile(loadSchema('fault-event.schema.json'));

describe('FakeBikes MQTT contract payloads', () => {
  for (const batteryPct of [0, 20, 100]) {
    it(`builds a valid docked telemetry payload at ${batteryPct}% battery`, () => {
      const payload = buildTelemetryPayload({
        hubId: '00000000-0000-0000-0000-000000000001',
        batteryPct,
        lockState: 'LOCKED',
      });

      assert.equal(validateTelemetry(payload), true, JSON.stringify(validateTelemetry.errors));
    });
  }

  it('builds a valid riding telemetry payload with null hubId', () => {
    const payload = buildTelemetryPayload({
      hubId: null,
      batteryPct: 75,
      lockState: 'UNLOCKED',
    });

    assert.equal(validateTelemetry(payload), true, JSON.stringify(validateTelemetry.errors));
  });

  const faultCodes: FaultCode[] = ['BRAKES', 'FLAT_TYRE', 'BATTERY', 'LOCK', 'LIGHTS'];
  for (const faultCode of faultCodes) {
    it(`builds a valid fault payload for ${faultCode}`, () => {
      const payload = buildFaultPayload(faultCode, `Fault check for ${faultCode}`);

      assert.equal(validateFault(payload), true, JSON.stringify(validateFault.errors));
    });
  }

  it('rejects invalid telemetry payloads', () => {
    const outOfRange = {
      ...buildTelemetryPayload({ hubId: 'hub-1', batteryPct: 80, lockState: 'LOCKED' }),
      batteryPct: 101,
    };
    const extraProperty = {
      ...buildTelemetryPayload({ hubId: 'hub-1', batteryPct: 80, lockState: 'LOCKED' }),
      unexpected: true,
    };

    assert.equal(validateTelemetry(outOfRange), false);
    assert.equal(validateTelemetry(extraProperty), false);
  });

  it('rejects invalid fault payloads', () => {
    const unknownFault = {
      ...buildFaultPayload('BRAKES'),
      faultCode: 'UNKNOWN',
    };

    assert.equal(validateFault(unknownFault), false);
  });
});
