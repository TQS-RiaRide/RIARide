package com.riaride.backoffice.internal.application;

import com.riaride.backoffice.internal.domain.KpiCalculator;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(BackofficeProperties.class)
class BackofficeConfiguration {

  @Bean
  KpiCalculator kpiCalculator(BackofficeProperties properties) {
    return new KpiCalculator(properties.availabilityTargetPct());
  }
}
