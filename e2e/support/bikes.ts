import { randomUUID } from 'node:crypto';
import mqtt, { type MqttClient } from 'mqtt';
import { MQTT_URL } from './env.ts';

// The platform reads the bikes only through MQTT (contracts/mqtt/, ADR 0006), so the tests stand
// in for the bikes they create, the way the simulator does for the other bikes: they publish each
// bike's telemetry and answer the platform's UNLOCK and LOCK commands. That makes the battery and
// the unlock confirmation (BR12, BR13) part of the arrange step, with no dependence on the
// simulator, which leaves these bikes alone by their code (uniqueBikeCode). A bike marked silent
// never answers, so its unlock is never confirmed.

const VEHICLES = 'riaride/vehicles';

interface Command {
  command: 'UNLOCK' | 'LOCK';
  hubId?: string | null;
}

export type FaultCode = 'BRAKES' | 'FLAT_TYRE' | 'BATTERY' | 'LOCK' | 'LIGHTS';

export interface TelemetryState {
  hubId: string | null;
  batteryPct: number;
  lockState: 'LOCKED' | 'UNLOCKED';
}

interface BikeState extends TelemetryState {
  silent: boolean;
}

// A hub position near Vila Ria; the platform takes the hub from hubId, not from the position.
const POSITION = { lat: 40.6443, lon: -8.6455 };

/** Builds a telemetry payload matching contracts/mqtt/telemetry.schema.json. */
export function buildTelemetryPayload(bike: TelemetryState) {
  return {
    messageId: randomUUID(),
    emittedAt: new Date().toISOString(),
    batteryPct: bike.batteryPct,
    lockState: bike.lockState,
    hubId: bike.hubId,
    position: POSITION,
  };
}

/** Builds a fault event payload matching contracts/mqtt/fault-event.schema.json. */
export function buildFaultPayload(faultCode: FaultCode, description = 'Reported by the tests') {
  return {
    messageId: randomUUID(),
    emittedAt: new Date().toISOString(),
    faultCode,
    description,
  };
}

export class FakeBikes {
  private readonly client: MqttClient;
  private readonly bikes = new Map<string, BikeState>();
  readonly commands: { code: string; command: Command['command'] }[] = [];

  private constructor(client: MqttClient) {
    this.client = client;
    client.on('message', (topic, payload) => {
      this.onCommand(topic, payload);
    });
  }

  static async connect(): Promise<FakeBikes> {
    const client = await mqtt.connectAsync(MQTT_URL, {
      clientId: `e2e-bikes-${randomUUID()}`,
      clean: true,
    });
    await client.subscribeAsync(`${VEHICLES}/+/commands`, { qos: 1 });
    return new FakeBikes(client);
  }

  /** Docks the bike, locked, at the hub with the given battery and reports it. */
  async dock(code: string, hubId: string, batteryPct: number): Promise<void> {
    this.bikes.set(code, { hubId, batteryPct, lockState: 'LOCKED', silent: false });
    await this.report(code);
  }

  /** The bike reports a fault on its events topic, as the simulator does (fault-event schema). */
  async fault(
    code: string,
    faultCode: FaultCode,
    description = 'Reported by the tests',
  ): Promise<void> {
    await this.client.publishAsync(
      `${VEHICLES}/${code}/events`,
      JSON.stringify(buildFaultPayload(faultCode, description)),
      { qos: 1 },
    );
  }

  /** The bike ignores every command from now on: an unlock is never confirmed (BR13). */
  silence(code: string): void {
    const bike = this.bikes.get(code);
    if (bike) bike.silent = true;
  }

  async disconnect(): Promise<void> {
    await this.client.endAsync();
  }

  private onCommand(topic: string, payload: Buffer): void {
    const code = topic.split('/')[2];
    const bike = this.bikes.get(code);
    if (!bike || bike.silent) return;
    let command: Command;
    try {
      command = JSON.parse(payload.toString('utf8')) as Command;
    } catch (error) {
      // Not this test's problem: a malformed command for one of its bikes is reported, not thrown.
      process.emitWarning(`Ignored a malformed command for ${code}: ${String(error)}`);
      return;
    }
    this.commands.push({ code, command: command.command });
    if (command.command === 'UNLOCK') {
      bike.lockState = 'UNLOCKED';
      bike.hubId = null;
    } else {
      bike.lockState = 'LOCKED';
      bike.hubId = command.hubId ?? bike.hubId;
    }
    this.report(code).catch((error: unknown) => {
      process.emitWarning(`Could not report ${code} after ${command.command}: ${String(error)}`);
    });
  }

  private async report(code: string): Promise<void> {
    const bike = this.bikes.get(code);
    if (!bike) throw new Error(`Bike ${code} is not docked by the tests`);
    await this.client.publishAsync(
      `${VEHICLES}/${code}/telemetry`,
      JSON.stringify(buildTelemetryPayload(bike)),
      { qos: 1 },
    );
  }
}
