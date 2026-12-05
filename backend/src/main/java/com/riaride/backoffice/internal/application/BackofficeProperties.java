package com.riaride.backoffice.internal.application;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Backoffice settings under {@code riaride.backoffice}, validated at startup.
 *
 * @param availabilityTargetPct the availability the operator commits to, in percent (RIA-122); a
 *     hotel below it is flagged as below the SLA
 */
@ConfigurationProperties("riaride.backoffice")
@Validated
public record BackofficeProperties(
    @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal availabilityTargetPct) {}
