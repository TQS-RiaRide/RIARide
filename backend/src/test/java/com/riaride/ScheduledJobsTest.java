package com.riaride;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.util.ClassUtils;

// Unit test (Surefire): reads the annotations without starting Spring.
class ScheduledJobsTest {

  // Without an initial delay Spring runs a periodic job as soon as the context starts, so it would
  // act on the data of other tests even with a long interval in the test configuration (RIA-54).
  @Test
  @Requirement("RIA-54")
  void shouldDelayTheFirstRunOfEveryPeriodicJob() {
    var jobs = scheduledMethods();

    assertThat(jobs).isNotEmpty();
    assertThat(jobs).filteredOn(job -> !hasDelayedFirstRun(job)).isEmpty();
  }

  private static List<Method> scheduledMethods() {
    var scanner = new ClassPathScanningCandidateComponentProvider(true);
    return scanner.findCandidateComponents(RiaRideApplication.class.getPackageName()).stream()
        .map(bean -> ClassUtils.resolveClassName(bean.getBeanClassName(), null))
        .flatMap(type -> Arrays.stream(type.getDeclaredMethods()))
        .filter(method -> !schedulesOf(method).isEmpty())
        .toList();
  }

  private static boolean hasDelayedFirstRun(Method job) {
    return schedulesOf(job).stream()
        .allMatch(schedule ->
            !schedule.cron().isEmpty()
                || schedule.initialDelay() > 0
                || !schedule.initialDelayString().isEmpty());
  }

  private static Set<Scheduled> schedulesOf(Method method) {
    return AnnotatedElementUtils.getMergedRepeatableAnnotations(method, Scheduled.class);
  }
}
