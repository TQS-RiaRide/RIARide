package com.riaride.accounts.internal.domain;

/** The state of a stay: active, checked out by the hotel, or cancelled before it started. */
public enum StayStatus {
  ACTIVE,
  CHECKED_OUT,
  CANCELLED
}
