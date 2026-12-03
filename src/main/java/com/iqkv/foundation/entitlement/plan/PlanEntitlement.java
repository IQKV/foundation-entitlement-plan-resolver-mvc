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

import java.util.Collections;
import java.util.Map;

/**
 * The plan feature set as returned by the billing service internal plans endpoint.
 *
 * <p>Only the fields consuming services care about are mapped; unknown JSON fields are ignored.
 *
 * <h3>Design</h3>
 * <ul>
 *   <li><b>Typed quota fields</b> ({@code maxUsers}, {@code maxProjects}) — kept as named
 *       {@code int} fields for compile-time safety. Negative values are rejected at
 *       construction. Enforce these at write time.</li>
 *   <li><b>Open feature map</b> ({@link #features}) — extensible
 *       {@code Map<String, PlanFeature>} keyed by feature code. O(1) lookup,
 *       no duplicate codes, insertion order preserved. Adding a new feature requires
 *       only a YAML change in the billing service — no recompilation here.</li>
 *   <li><b>Typed meters map</b> ({@link #meters}) — extensible
 *       {@code Map<String, MeterAllowance>} keyed by metered metric key, declaring the
 *       per-plan consumption cap. Adding an allowance requires only a YAML change in the
 *       billing service — no recompilation here.</li>
 * </ul>
 *
 * <p>Add typed fields only for quotas services actually enforce at write time.
 * Everything else belongs in the {@code features} map.
 *
 * <p>{@code maxUsers} and {@code maxProjects} use {@code 0} to mean "unlimited".
 *
 * <p>{@code pricingModel} is an optional string carrying the billing pricing mode
 * ({@code "FLAT"}, {@code "PER_SEAT"}, or {@code "METERED"}). {@code null} means the billing service has not
 * yet been updated; treat as {@code FLAT}.
 *
 * <p>Usage example — quota enforcement and feature check at write time:
 * <pre>
 *   final PlanEntitlement f = planResolver.resolveEntitlement(request.getHeader("X-Plan-Code"));
 *   if (f.maxProjects() > 0 &amp;&amp; current &gt;= f.maxProjects()) {
 *       throw new PlanQuotaExceededException(...);
 *   }
 *   if (f.has("custom_domain")) { ... }
 * </pre>
 */
public record PlanEntitlement(
    int maxUsers,
    int maxProjects,
    Map<String, PlanFeature> features,
    String pricingModel,
    Map<String, MeterAllowance> meters
) {

  /**
   * Safe fallback when the plan code is unknown or the cache is empty.
   */
  public static final PlanEntitlement NONE = new PlanEntitlement(1, 1, Collections.emptyMap(), null, Collections.emptyMap());

  public PlanEntitlement {
    if (maxUsers < 0) {
      throw new IllegalArgumentException("maxUsers must be >= 0");
    }
    if (maxProjects < 0) {
      throw new IllegalArgumentException("maxProjects must be >= 0");
    }
    features = features != null ? Collections.unmodifiableMap(features) : Collections.emptyMap();
    meters = meters != null ? Collections.unmodifiableMap(meters) : Collections.emptyMap();
  }

  /**
   * Returns {@code true} if the feature map contains an entry for the given code
   * whose value is {@code "true"} (case-insensitive). O(1) lookup.
   *
   * <p>Use this for display-only boolean features. For quota enforcement use the
   * typed fields {@link #maxUsers()} and {@link #maxProjects()} directly.
   *
   * @param code the feature code (e.g. {@code "priority_support"})
   */
  public boolean has(final String code) {
    if (code == null || code.isBlank()) {
      return false;
    }
    final PlanFeature feature = features.get(code);
    return feature != null && feature.isEnabled();
  }

  /**
   * Returns {@code true} if the plan uses per-seat pricing.
   * Falls back to {@code false} (flat) when {@code pricingModel} is absent — safe for
   * existing plans that pre-date the per-seat billing feature.
   */
  public boolean isPerSeat() {
    return "PER_SEAT".equalsIgnoreCase(pricingModel);
  }

  /**
   * Returns {@code true} if the plan uses metered/usage-based pricing.
   */
  public boolean isMetered() {
    return "METERED".equalsIgnoreCase(pricingModel);
  }

  /**
   * Returns {@code true} if the plan uses flat pricing.
   * {@code null} or unrecognised values are treated as flat — safe for existing plans
   * that pre-date the per-seat and metered billing features.
   */
  public boolean isFlatPricing() {
    return !isPerSeat() && !isMetered();
  }
}
