package com.riaride;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;

// Unit test (Surefire): the demo data is refreshed only where the `demo` profile loads it
// (RIA-1144). What a refresh does is checked against PostgreSQL in DemoDataIT.
class DemoDataRefresherTest {

  private final ApplicationContextRunner context =
      new ApplicationContextRunner()
          .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
          .withUserConfiguration(DemoDataRefresher.class);

  @Test
  void shouldRefreshTheDemoDataWithTheDemoProfile() {
    context
        .withPropertyValues("spring.profiles.active=demo")
        .run(app -> assertThat(app).hasSingleBean(DemoDataRefresher.class));
  }

  @Test
  void shouldNotTouchTheDataWithoutTheDemoProfile() {
    context.run(app -> assertThat(app).doesNotHaveBean(DemoDataRefresher.class));
  }
}
