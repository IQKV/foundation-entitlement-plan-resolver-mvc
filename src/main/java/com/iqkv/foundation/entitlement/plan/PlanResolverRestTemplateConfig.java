package com.iqkv.foundation.entitlement.plan;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

/**
 * Provides a named {@link RestTemplate} for {@link PlanResolver}.
 *
 * <p>Named to avoid ambiguity if the consuming service already defines a default RestTemplate.
 * Override by declaring your own {@code @Bean("entitlementBillingPlanRestTemplate")} — for example
 * to add auth headers, timeouts, or a custom error handler.
 *
 * <p>Registers {@link BillingServiceErrorHandler} to extract and preserve error details
 * from billing service responses.
 */
@Configuration
public class PlanResolverRestTemplateConfig {

  @Bean("entitlementBillingPlanRestTemplate")
  @ConditionalOnMissingBean(name = "entitlementBillingPlanRestTemplate")
  public RestTemplate entitlementBillingPlanRestTemplate() {
    final var restTemplate = new RestTemplate();
    restTemplate.setErrorHandler(new BillingServiceErrorHandler());
    return restTemplate;
  }
}
