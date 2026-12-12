package com.riaride.accounts.internal.web;

import com.riaride.accounts.internal.domain.Role;
import jakarta.validation.constraints.NotNull;
import java.util.Set;

// The staff roles the account must have after the change (RIA-113); an empty set takes them all
// away. An unknown role name is rejected when the body is read.
record ChangeRolesRequest(@NotNull Set<@NotNull Role> roles) {}
