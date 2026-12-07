/*
 * Copyright 2026 iQKV Foundation Team.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.iqkv.foundation.entitlement.plan;

/**
 * Thrown when adding the requested amount of a metered resource would exceed the
 * caller's plan allowance for that metric.
 *
 * <p>Maps to HTTP {@code 402 Payment Required} — the caller is authenticated and authorized
 * by role, but their plan quota for the metric is exhausted. The response body carries
 * {@code metricKey}, {@code current}, {@code requestedDelta} and {@code limit} so the UI
 * can show a targeted upgrade prompt.
 *
 * <p>Consuming services should catch this exception in a {@code @ControllerAdvice} and
 * translate it to the appropriate HTTP response.
 */
public class PlanQuotaExceededException extends RuntimeException {

  private final String metricKey;
  private final long current;
  private final long requestedDelta;
  private final long limit;

  public PlanQuotaExceededException(
      final String metricKey, final long current, final long requestedDelta, final long limit) {
    super("Quota exceeded for '" + metricKey + "': " + (current + requestedDelta)
        + " would exceed the plan limit of " + limit + ".");
    this.metricKey = metricKey;
    this.current = current;
    this.requestedDelta = requestedDelta;
    this.limit = limit;
  }

  public String getMetricKey() {
    return metricKey;
  }

  public long getCurrent() {
    return current;
  }

  public long getRequestedDelta() {
    return requestedDelta;
  }

  public long getLimit() {
    return limit;
  }
}
