package com.riaride.observability.internal;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.Status;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

// The backend's health and that of each external service it needs, as the gauge riaride_health_up
// (RIA-175): 1 while the status is UP, 0 otherwise, and no value when the indicator does not exist
// (MQTT turned off) or has not been read yet. Prometheus cannot read the health endpoint, and the
// deployment dashboard shows one UP/DOWN tile per component from this gauge. "backend" is the
// overall status, which is DOWN when any component is.
//
// The indicators are read on a thread of their own, every refresh interval, and the gauge shows
// the last result. Reading them during a scrape would make the scrape wait for them: with the
// database stopped, the database check waits for Hikari's connection timeout (30 s), longer than
// Prometheus waits for a scrape, so every metric would go missing (found while testing RIA-175).
// A stopped database shows DOWN within that timeout plus one interval.
@Component
class HealthMetrics implements MeterBinder, SmartLifecycle {

  private static final Logger log = LoggerFactory.getLogger(HealthMetrics.class);

  static final String BACKEND = "backend";

  // Dashboard name of the component, then the health component that checks it.
  private static final Map<String, String> COMPONENTS =
      Map.of(BACKEND, "", "database", "db", "keycloak", "keycloak", "mqtt", "mqtt");

  private final ObjectProvider<HealthEndpoint> health;
  private final Duration interval;
  private final Map<String, Double> values = new ConcurrentHashMap<>();
  private volatile ScheduledExecutorService refresher;

  HealthMetrics(
      ObjectProvider<HealthEndpoint> health,
      @Value("${riaride.observability.health-refresh-interval:10s}") Duration interval) {
    this.health = health;
    this.interval = interval;
  }

  @Override
  public void bindTo(MeterRegistry registry) {
    for (var name : COMPONENTS.keySet()) {
      Gauge.builder("riaride.health.up", values, map -> map.getOrDefault(name, Double.NaN))
          .description("1 while the component's health status is UP, else 0")
          .tag("component", name)
          .register(registry);
    }
  }

  // Reads every indicator once and keeps the results for the gauge.
  void refresh() {
    COMPONENTS.forEach((name, path) -> values.put(name, up(path)));
  }

  // path: the health component, or empty for the overall status.
  private double up(String path) {
    try {
      var status = status(path);
      if (status == null) {
        return Double.NaN;
      }
      return Status.UP.equals(status) ? 1 : 0;
    } catch (RuntimeException failure) {
      log.warn("Health of {} could not be read: {}", path, failure.getClass().getSimpleName());
      return 0;
    }
  }

  // The status from the health endpoint, or null when the component does not exist. The unit test
  // overrides it: HealthDescriptor is sealed, so Mockito cannot mock it.
  Status status(String path) {
    var endpoint = health.getIfAvailable();
    if (endpoint == null) {
      return null;
    }
    var descriptor = path.isEmpty() ? endpoint.health() : endpoint.healthForPath(path);
    return descriptor == null ? null : descriptor.getStatus();
  }

  @Override
  public void start() {
    var executor =
        Executors.newSingleThreadScheduledExecutor(task -> {
          var thread = new Thread(task, "health-metrics");
          thread.setDaemon(true);
          return thread;
        });
    executor.scheduleWithFixedDelay(this::refresh, 0, interval.toMillis(), TimeUnit.MILLISECONDS);
    refresher = executor;
  }

  @Override
  public void stop() {
    var executor = refresher;
    if (executor != null) {
      executor.shutdownNow();
      refresher = null;
    }
  }

  @Override
  public boolean isRunning() {
    return refresher != null;
  }
}
