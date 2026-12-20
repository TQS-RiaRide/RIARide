@RIA-175
Feature: Observability and error tracing
  As an operator or developer, I want health, Prometheus metrics and error trace ids to be
  exposed on the right ports, so that deployments can be monitored without leaking internals.

  Scenario: The public health endpoint reports only the status
    When an unauthenticated client checks the public health endpoint
    Then the response status is 200
    And the health response contains only the status "UP"

  Scenario: Prometheus metrics are served on the management port only
    When an unauthenticated client requests Prometheus metrics on the public port
    Then the response is a problem detail with status 401
    When an unauthenticated client requests Prometheus metrics on the management port
    Then the response status is 200
    And the Prometheus response exposes "riaride_" metrics

  Scenario: API error responses carry a trace id
    When an unauthenticated client calls "/api/v1/me"
    Then the response is a problem detail with status 401
    And the problem detail carries a valid traceId
