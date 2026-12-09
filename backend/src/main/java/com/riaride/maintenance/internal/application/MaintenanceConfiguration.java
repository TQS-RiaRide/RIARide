package com.riaride.maintenance.internal.application;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// Scheduling runs SlaBreachJob (riaride.maintenance.sla-check-interval, RIA-95).
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MaintenanceProperties.class)
@EnableScheduling
class MaintenanceConfiguration {}
