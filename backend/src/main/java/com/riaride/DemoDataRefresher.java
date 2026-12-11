package com.riaride;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

// Keeps the demo data of the `demo` profile usable on a stack that runs for weeks (RIA-1144).
// Flyway applies the seed only when its file changes, so it is also applied on every start and once
// a day: it extends the demo stays before they end and adds the month that just ended. Applying it
// again changes nothing else.
@Component
@Profile("demo")
class DemoDataRefresher {

  private static final String SEED = "db/demo/R__demo_data.sql";

  private final JdbcTemplate jdbc;

  DemoDataRefresher(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  // In one transaction: the seed uses temporary tables, and a half-added month would stay so.
  @EventListener(ApplicationReadyEvent.class)
  @Scheduled(cron = "0 5 0 * * *", zone = "Europe/Lisbon")
  @Transactional
  public void refresh() {
    jdbc.execute(seed());
  }

  private static String seed() {
    try {
      return new ClassPathResource(SEED).getContentAsString(StandardCharsets.UTF_8);
    } catch (IOException unreadable) {
      throw new UncheckedIOException(unreadable);
    }
  }
}
