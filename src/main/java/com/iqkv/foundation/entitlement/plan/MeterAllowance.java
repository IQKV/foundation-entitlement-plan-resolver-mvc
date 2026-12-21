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
