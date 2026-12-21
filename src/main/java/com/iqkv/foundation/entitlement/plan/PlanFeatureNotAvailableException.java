package com.iqkv.foundation.entitlement.plan;

/**
 * Thrown when the caller's active subscription plan does not include the requested feature.
 *
 * <p>Maps to HTTP {@code 403 Forbidden} — the caller is authenticated and authorized by role,
 * but their plan does not grant access to this capability. The response body carries
 * {@code featureCode} so the UI can show a targeted upgrade prompt.
 *
 * <p>Consuming services should catch this exception in a {@code @ControllerAdvice} and
 * translate it to the appropriate HTTP response.
 */
public class PlanFeatureNotAvailableException extends RuntimeException {

  private final String featureCode;

  public PlanFeatureNotAvailableException(final String featureCode) {
    super("Feature '" + featureCode + "' is not available on your current plan. Upgrade to access this feature.");
    this.featureCode = featureCode;
  }

  public String getFeatureCode() {
    return featureCode;
  }
}
