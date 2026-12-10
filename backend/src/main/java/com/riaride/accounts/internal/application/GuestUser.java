package com.riaride.accounts.internal.application;

/**
 * The identity provider's user for a sign-up.
 *
 * @param id the user's id in the identity provider
 * @param created false when an orphan user, left behind by an earlier sign-up that failed locally,
 *     was reused instead of a new one created
 */
public record GuestUser(String id, boolean created) {}
