#!/usr/bin/env bash
# Sourced, never run: the client scope Keycloak 26.8.2 asks of a client that calls its Admin API.
# The caller defines kcadm (kcadm.sh in the Keycloak container, already logged in) and REALM.
# shellcheck shell=bash

# Keycloak 26.8.2 checks that a token sent to its Admin REST API was issued for it, which the
# built-in client scope kc-admin-api adds as the audience. Only admin-cli and the admin console
# get that scope on upgrade, so the backend's service client, whose token creates the guests'
# accounts, is given it as a default scope: without it the Admin API answers 401. Idempotent;
# a Keycloak older than 26.8.2 has no such scope, and nothing is needed there.
grant_admin_api_scope() {
  local client_id=$1 scope_id
  scope_id="$(kcadm get client-scopes -r "$REALM" --fields id,name --format csv --noquotes | tr -d '\r' | sed -n 's/^\(.*\),kc-admin-api$/\1/p')"
  if [[ -z "$scope_id" ]]; then
    echo "This Keycloak has no kc-admin-api scope; the Admin API needs none."
    return 0
  fi
  kcadm update "clients/$client_id/default-client-scopes/$scope_id" -r "$REALM"
  echo "The client has the kc-admin-api scope."
}
