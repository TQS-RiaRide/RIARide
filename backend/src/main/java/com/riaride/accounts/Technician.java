package com.riaride.accounts;

/**
 * A technician an operator can give a maintenance ticket to (RIA-93).
 *
 * @param id the Keycloak user id, which is what an assignment stores
 * @param name the name shown to the operator
 */
public record Technician(String id, String name) {}
