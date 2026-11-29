package com.riaride.acceptance;

import com.riaride.accounts.TechnicianDirectory;
import java.util.concurrent.atomic.AtomicInteger;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

// Counts the technician checks the application makes through the accounts module's public API
// (TechnicianDirectory.isTechnician, RIA-93), so a scenario can show that a request refused for
// its format or an unknown ticket never reaches the identity provider. The real directory still
// answers every call: the decorator only counts. Imported by CucumberSpringConfiguration only.
@TestConfiguration(proxyBeanMethods = false)
public class TechnicianDirectoryCalls {

  private static final AtomicInteger CHECKS = new AtomicInteger();

  public static int checks() {
    return CHECKS.get();
  }

  public static void reset() {
    CHECKS.set(0);
  }

  @Bean
  static BeanPostProcessor countTechnicianChecks() {
    return new BeanPostProcessor() {
      @Override
      public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (!(bean instanceof TechnicianDirectory)) {
          return bean;
        }
        var proxy = new ProxyFactory(bean);
        proxy.addAdvice(
            (MethodInterceptor)
                invocation -> {
                  if ("isTechnician".equals(invocation.getMethod().getName())) {
                    CHECKS.incrementAndGet();
                  }
                  return invocation.proceed();
                });
        return proxy.getProxy();
      }
    };
  }
}
