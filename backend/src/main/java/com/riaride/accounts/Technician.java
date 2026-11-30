package com.riaride.accounts;

// A technician an operator can give a maintenance ticket to (RIA-93): the Keycloak user id, which
// is what an assignment stores, and the name shown to the operator.
public record Technician(String id, String name) {}
