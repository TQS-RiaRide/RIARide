import { describe, expect, it } from 'vitest';
import { requestBody } from './api';
import { parseHub } from './parse';

// The checks against the OpenAPI document happen in the type check (npm run build): each expected
// type error below fails the build if the contract stops refusing that mistake.

describe('requestBody', () => {
  it('should send the body unchanged when it matches its schema', () => {
    const body = { vehicleCode: 'RL-001' };

    expect(requestBody('StartTripRequest', body)).toBe(body);
  });

  it('should accept null in an optional field, which the backend reads as absent', () => {
    const body = requestBody('RegisterHubRequest', {
      name: 'Farol da Barra',
      kind: 'TOURIST_SPOT',
      hotel: null,
      latitude: 40.64,
      longitude: -8.74,
      capacity: 6,
    });

    expect(body.hotel).toBeNull();
  });

  it('should refuse at compile time a field the schema does not declare', () => {
    // @ts-expect-error The API names the field vehicleCode, not bikeCode.
    const body = requestBody('StartTripRequest', { bikeCode: 'RL-001' });

    expect(body).toEqual({ bikeCode: 'RL-001' });
  });

  it('should refuse at compile time a value of the wrong type', () => {
    // @ts-expect-error The capacity is a number in the API.
    const body = requestBody('ChangeHubCapacityRequest', { capacity: '6' });

    expect(body).toEqual({ capacity: '6' });
  });

  it('should refuse at compile time a body without a field the schema requires', () => {
    // @ts-expect-error Ending a trip needs the hub.
    const body = requestBody('EndTripRequest', {});

    expect(body).toEqual({});
  });
});

describe('parsers typed by the API schema', () => {
  it('should read a hub through the fields HubResponse declares', () => {
    const hub = parseHub({
      id: 'h-1',
      name: 'Farol da Barra',
      kind: 'TOURIST_SPOT',
      latitude: 40.64,
      longitude: -8.74,
      capacity: 6,
      dockedBikes: 2,
      freeSlots: 4,
    });

    expect(hub.freeSlots).toBe(4);
  });
});
