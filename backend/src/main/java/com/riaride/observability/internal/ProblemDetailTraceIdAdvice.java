package com.riaride.observability.internal;

import com.riaride.observability.TraceIds;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

// Adds the request's trace id to every RFC 9457 problem detail the API answers with, from the
// modules' exception handlers and from Spring MVC's own (RIA-175). It is an extension member
// (RFC 9457, section 3.2): clients that do not know it ignore it. It is the id of the request, not
// data, so it reveals nothing about the system.
@RestControllerAdvice
class ProblemDetailTraceIdAdvice implements ResponseBodyAdvice<Object> {

  static final String TRACE_ID = "traceId";

  private final TraceIds traceIds;

  ProblemDetailTraceIdAdvice(TraceIds traceIds) {
    this.traceIds = traceIds;
  }

  @Override
  public boolean supports(
      MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
    return true;
  }

  @Override
  public Object beforeBodyWrite(
      Object body,
      MethodParameter returnType,
      MediaType selectedContentType,
      Class<? extends HttpMessageConverter<?>> selectedConverterType,
      ServerHttpRequest request,
      ServerHttpResponse response) {
    if (body instanceof ProblemDetail problem) {
      traceIds.current().ifPresent(traceId -> problem.setProperty(TRACE_ID, traceId));
    }
    return body;
  }
}
