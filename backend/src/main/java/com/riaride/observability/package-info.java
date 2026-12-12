// Observability shared by every module (RIA-175): the trace id of the current request, added to
// every problem detail, and the status of the backend's external services as metrics for the
// deployment dashboard (QA Manual 4.3).
@org.springframework.modulith.ApplicationModule(displayName = "Observability")
package com.riaride.observability;
