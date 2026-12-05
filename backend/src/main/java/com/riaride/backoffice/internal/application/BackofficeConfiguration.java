package com.riaride.backoffice.internal.application;

import com.riaride.backoffice.internal.domain.KpiCalculator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class BackofficeConfiguration {

  @Bean
  KpiCalculator kpiCalculator() {
    return new KpiCalculator();
  }
}
