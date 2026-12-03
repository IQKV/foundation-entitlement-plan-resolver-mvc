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
 * A per-plan allowance for a single metered metric key, as returned by the billing service
 * internal plans endpoint under {@code entitlement.meters.<metricKey>}.
 *
 * <p>Carries only the declared allowance — the metric key is registered in the platform
 * metric catalog and actual consumption is tracked by the resource owner, keeping this
 * shared carrier domain-agnostic.
 *
 * @param unit   the metric unit ({@code BYTES}, {@code COUNT}, {@code DURATION_MS},
 *               {@code CURRENCY_MINOR}, {@code RATIO})
 * @param limit  allowance per period; {@code 0} means unlimited
 * @param period the allowance window ({@code MONTH}, {@code DAY}, {@code TOTAL});
 *               {@code null} means the plan's billing period
 */
public record MeterAllowance(
    String unit,
    long limit,
    String period
) {
  public MeterAllowance {
    if (limit < 0) {
      throw new IllegalArgumentException("limit must be >= 0");
    }
  }
}
