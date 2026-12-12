package com.riaride.accounts.internal.web;

import jakarta.validation.constraints.NotNull;

// Activates or deactivates an account (RIA-113).
record ChangeStatusRequest(@NotNull Boolean active) {}
