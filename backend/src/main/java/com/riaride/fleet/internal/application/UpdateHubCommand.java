package com.riaride.fleet.internal.application;

/** A hub's new name and position (RIA-1149), unvalidated. */
public record UpdateHubCommand(String name, double latitude, double longitude) {}
