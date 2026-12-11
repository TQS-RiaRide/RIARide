import type { components } from './api.gen';

// The API contract (RIA-1107). api.gen.ts is generated from the OpenAPI document the backend
// serves, committed in contracts/openapi/ (npm run api:types). The parsers read only the fields
// these schemas declare and the requests are checked against them, so a field the backend renames
// or removes fails the type check instead of breaking a screen at run time.

export type ApiSchemas = components['schemas'];

/** A request or response body, as the OpenAPI document describes it. */
export type ApiBody<K extends keyof ApiSchemas> = ApiSchemas[K];

/** A response body before it is checked: the documented fields, of unknown value. */
export type ApiFields<K extends keyof ApiSchemas> = {
  readonly [F in keyof ApiSchemas[K]]?: unknown;
};

/**
 * What a request may send for a schema. The document marks no field nullable, but the backend
 * reads an optional field sent as null as absent, so null is allowed where the field is optional.
 */
export type ApiRequest<K extends keyof ApiSchemas> = {
  [F in keyof ApiSchemas[K]]: undefined extends ApiSchemas[K][F]
    ? ApiSchemas[K][F] | null
    : ApiSchemas[K][F];
};

/**
 * A request body checked against its OpenAPI schema: a field the schema does not declare, or a
 * value of the wrong type, fails the type check. Returns the body unchanged.
 */
export function requestBody<K extends keyof ApiSchemas, T extends ApiRequest<K>>(
  _schema: K,
  body: T & { readonly [F in Exclude<keyof T, keyof ApiSchemas[K]>]: never },
): T {
  return body;
}
