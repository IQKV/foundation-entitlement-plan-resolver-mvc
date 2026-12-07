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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Guard component for plan metered-quota checks.
 *
 * <p>Acts as the single authoritative gate for "does this plan allow N more units of metric M?"
 * decisions. All callers pass the {@code planCode} extracted from the caller's JWT
 * ({@code plan_code} claim) together with the metered {@code metricKey} and the
 * <strong>current consumption</strong> of the metric; this guard resolves the allowance from the
 * local {@link PlanResolver} — no remote call is made at check time.
 *
 * <p>Consumption is supplied by the caller because the resource owner tracks it authoritatively
 * (e.g. a service counting its own rows). This keeps the guard free of any metering dependency
 * and makes the {@link PlanResolver} refresh interval harmless: only the allowance is cached,
 * and plans change rarely.
 *
 * <p>A metric is considered <em>unlimited</em> when the plan declares no allowance for it, or
 * when the declared {@link MeterAllowance#limit()} is {@code 0}. Both cases allow the operation.
 *
 * <p>Registered automatically via {@link PlanResolverAutoConfiguration}.
 * Override by declaring your own {@code planQuotaGuard} bean.
 *
 * <p>Usage example:
 * <pre>{@code
 *   // At the write boundary, with plan_code sourced from the caller's JWT:
 *   final long current = venueRepository.countByTenant(tenantKey);
 *   planQuotaGuard.require(planCode, CatalogMetricKeys.CATALOG_VENUES, current, 1);
 *   // Proceeds if within the plan allowance; throws PlanQuotaExceededException otherwise.
 * }</pre>
 */
public class PlanQuotaGuard {

  private static final Logger log = LoggerFactory.getLogger(PlanQuotaGuard.class);

  private final PlanResolver planResolver;

  public PlanQuotaGuard(final PlanResolver planResolver) {
    this.planResolver = planResolver;
  }

  /**
   * Returns {@code true} if the plan permits {@code current + requestedDelta} units of the metric.
   *
   * <p>Returns {@code true} when the plan declares no allowance for {@code metricKey},
   * when the allowance {@code limit} is {@code 0} (unlimited), or when the resulting total
   * stays within the limit. A negative {@code requestedDelta} (deletion) never exceeds a limit.
   *
   * @param planCode       the caller's active plan code (e.g. {@code "pro-monthly"}),
   *                       typically extracted from the {@code plan_code} JWT claim;
   *                       {@code null} or blank resolves to {@link PlanEntitlement#NONE}
   * @param metricKey      the metered metric key (e.g. {@code "catalog.venues"}); {@code null}
   *                       or blank is treated as an unmetered metric (unlimited)
   * @param current        the current consumption of the metric, supplied by the resource owner
   * @param requestedDelta the amount about to be added (use a negative value for removals)
   * @return {@code true} if the operation stays within the plan allowance, {@code false} otherwise
   */
  public boolean withinQuota(
      final String planCode, final String metricKey, final long current, final long requestedDelta) {
    final MeterAllowance allowance = resolveAllowance(planCode, metricKey);
    if (allowance == null || allowance.limit() == 0) {
      return true;
    }
    return current + requestedDelta <= allowance.limit();
  }

  /**
   * Asserts that the plan permits {@code current + requestedDelta} units of the metric.
   * Throws {@link PlanQuotaExceededException} when the allowance would be exceeded.
   *
   * <p>Intended to be called at the write boundary before persisting the resource, with the
   * {@code planCode} sourced from the caller's JWT {@code plan_code} claim and {@code current}
   * supplied by the resource owner.
   *
   * @param planCode       the caller's active plan code; {@code null} or blank resolves to
   *                       {@link PlanEntitlement#NONE}
   * @param metricKey      the metered metric key (e.g. {@code "catalog.venues"});
   *                       {@code null} or blank is treated as an unmetered metric (allowed)
   * @param current        the current consumption of the metric
   * @param requestedDelta the amount about to be added (use a negative value for removals)
   * @throws PlanQuotaExceededException if the resulting total would exceed the plan allowance
   */
  public void require(
      final String planCode, final String metricKey, final long current, final long requestedDelta) {
    final MeterAllowance allowance = resolveAllowance(planCode, metricKey);
    if (allowance == null || allowance.limit() == 0) {
      return;
    }
    if (current + requestedDelta > allowance.limit()) {
      log.debug("Plan quota check failed: planCode={}, metricKey={}, current={}, requestedDelta={}, limit={}",
          planCode, metricKey, current, requestedDelta, allowance.limit());
      throw new PlanQuotaExceededException(metricKey, current, requestedDelta, allowance.limit());
    }
  }

  private MeterAllowance resolveAllowance(final String planCode, final String metricKey) {
    if (metricKey == null || metricKey.isBlank()) {
      return null;
    }
    return planResolver.resolveEntitlement(planCode).meters().get(metricKey);
  }
}
