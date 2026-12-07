# Foundation Entitlement Plan Resolver MVC 🔐

Spring Boot auto-configuration library that provides an in-memory billing plan catalog cache,
plan feature DTOs, a feature guard, a metered-quota guard, and the corresponding exceptions for
non-reactive microservices that enforce billing plan entitlements.

## About

This library gives any MVC (servlet-stack) microservice a zero-boilerplate way to answer the
questions _"does the caller's plan include feature X?"_ and _"does it allow N more units of
metric M?"_ at the request boundary:

- **In-memory plan cache** — `PlanResolver` fetches `GET /api/v1/billing/internal/plans` from the
  billing service at startup and refreshes on a configurable schedule (default: every 10 minutes).
  No remote call is made at check time — all entitlement decisions are resolved from local memory.
- **Graceful degradation** — falls back to the last known state when the billing service is
  temporarily unreachable. The cache is only empty when the service starts while billing is
  completely unavailable.
- **Feature guard** — `PlanFeatureGuard` provides a single authoritative gate with two methods:
  `hasFeature()` for conditional logic and `require()` to assert and throw on failure.
- **Quota guard** — `PlanQuotaGuard` checks a metered allowance (from `PlanEntitlement.meters`)
  against live consumption you supply: `withinQuota()` for conditional logic and `require()` to
  assert and throw `PlanQuotaExceededException`. This guard is allowance-only — consumption is
  tracked by the resource owner, so no metering dependency is required at check time.
- **Typed quota fields** — `PlanEntitlement` carries `maxUsers` and `maxProjects` as named `int`
  fields for compile-time safety, plus an open `Map<String, PlanFeature>` for extensible boolean
  features and a `Map<String, MeterAllowance>` for extensible metered allowances, both addable
  without recompilation.
- **Auto-configured** — zero setup in the consuming service. All beans are registered via Spring
  Boot auto-configuration and each is individually overridable via `@ConditionalOnMissingBean`.

## Quick Links

- [API Documentation](./docs/api/README.md)
- [Architecture Overview](./docs/architecture/README.md)
- [Contributing Guidelines](.github/CONTRIBUTING.md)

## Tech Stack

- Java 25
- Spring Boot (auto-configuration, `RestTemplate`, `@Scheduled`)
- Maven 3.9+

## Installation

Add the dependency to your `pom.xml`:

```xml
<dependency>
    <groupId>com.iqkv</groupId>
    <artifactId>foundation-entitlement-plan-resolver-mvc</artifactId>
    <version>0.24.0</version>
</dependency>
```

No `@EnableXxx` or `@Import` annotation is needed. The library registers itself via
`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`.

## Configuration

```yaml
iqkv:
    billing:
        service-url: http://foundation-billing-service # default
        plan-refresh-interval: PT10M # default, ISO-8601 duration
```

| Property                             | Default                             | Description                                             |
| ------------------------------------ | ----------------------------------- | ------------------------------------------------------- |
| `iqkv.billing.service-url`           | `http://foundation-billing-service` | Base URL of the billing service                         |
| `iqkv.billing.plan-refresh-interval` | `PT10M`                             | How often to refresh the plan cache (ISO-8601 duration) |

## Usage

### Feature guard at the controller boundary

Inject `PlanFeatureGuard` and call `require()` before delegating to the service layer.
The `planCode` is sourced from the caller's JWT `plan_code` claim.

```java
@RestController
@RequestMapping("/api/v1/analytics")
public class AnalyticsController {

    private final PlanFeatureGuard planFeatureGuard;
    private final AnalyticsService analyticsService;

    // ...

    @GetMapping("/advanced")
    public ResponseEntity<AnalyticsReport> advancedReport(
            @RequestHeader("X-Plan-Code") String planCode) {
        planFeatureGuard.require(planCode, "advanced_analytics");
        return ResponseEntity.ok(analyticsService.getAdvancedReport());
    }
}
```

Map `PlanFeatureNotAvailableException` to HTTP 403 in a `@ControllerAdvice`:

```java
@ExceptionHandler(PlanFeatureNotAvailableException.class)
public ResponseEntity<ErrorResponse> handlePlanFeatureNotAvailable(
        PlanFeatureNotAvailableException ex) {
    return ResponseEntity.status(HttpStatus.FORBIDDEN)
        .body(new ErrorResponse("PLAN_FEATURE_NOT_AVAILABLE", ex.getMessage(), ex.getFeatureCode()));
}
```

### Metered-quota guard at the write boundary

Inject `PlanQuotaGuard` and call `require()` before persisting, passing the metric key and the
**current consumption** you track yourself. The allowance comes from `PlanEntitlement.meters`;
a metric with no declared allowance (or a `0` limit) is treated as unlimited.

```java
@Service
public class VenueService {

    private final PlanQuotaGuard planQuotaGuard;
    private final VenueRepository venueRepository;

    // ...

    public Venue createVenue(String planCode, String tenantKey, CreateVenueRequest request) {
        final long current = venueRepository.countByTenant(tenantKey);
        planQuotaGuard.require(planCode, CatalogMetricKeys.CATALOG_VENUES, current, 1);
        // proceeds if within the plan allowance; throws PlanQuotaExceededException otherwise
        return venueRepository.insert(request);
    }
}
```

Metric keys are declared by the service that owns the resource (e.g.
`CatalogMetricKeys.CATALOG_VENUES = "catalog.venues"`), so the reporting site and the guard
site share a single constant. Keys shared across services belong in a shared domain artifact.

Map `PlanQuotaExceededException` to HTTP 402 in a `@ControllerAdvice`:

```java
@ExceptionHandler(PlanQuotaExceededException.class)
public ResponseEntity<ErrorResponse> handlePlanQuotaExceeded(
        PlanQuotaExceededException ex) {
    return ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED)
        .body(new ErrorResponse("PLAN_QUOTA_EXCEEDED", ex.getMessage(), ex.getMetricKey()));
}
```

For typed non-metered fields (`maxUsers`, `maxProjects`), resolve the entitlement directly:

```java
final PlanEntitlement entitlement = planResolver.resolveEntitlement(planCode);
if (entitlement.maxProjects() > 0 && currentCount >= entitlement.maxProjects()) {
    throw new PlanQuotaExceededException("projects", currentCount, 1, entitlement.maxProjects());
}
```

### Conditional display logic

```java
PlanEntitlement entitlement = planResolver.resolveEntitlement(planCode);

if (entitlement.has("custom_domain")) {
    // show custom domain settings
}

if (entitlement.isPerSeat()) {
    // show per-seat billing breakdown
}
```

## API Reference

### `PlanResolver`

| Method                                | Description                                                                                    |
| ------------------------------------- | ---------------------------------------------------------------------------------------------- |
| `resolveEntitlement(String planCode)` | Returns `PlanEntitlement` for the plan; falls back to `PlanEntitlement.NONE` for unknown codes |
| `refresh()`                           | Manually trigger a cache refresh (also runs on the configured schedule)                        |

### `PlanEntitlement`

| Member             | Type                          | Description                                                                  |
| ------------------ | ----------------------------- | ---------------------------------------------------------------------------- |
| `maxUsers`         | `int`                         | Max users allowed; `0` means unlimited                                       |
| `maxProjects`      | `int`                         | Max projects allowed; `0` means unlimited                                    |
| `features`         | `Map<String, PlanFeature>`    | Open feature map keyed by feature code                                       |
| `meters`           | `Map<String, MeterAllowance>` | Open metered-allowance map keyed by metric key; `limit == 0` means unlimited |
| `pricingModel`     | `String`                      | `"FLAT"` or `"PER_SEAT"`; `null` treated as flat                             |
| `has(String code)` | `boolean`                     | Returns `true` if the feature exists and its value is `"true"`               |
| `isPerSeat()`      | `boolean`                     | Returns `true` when `pricingModel` is `"PER_SEAT"`                           |
| `isFlatPricing()`  | `boolean`                     | Returns `true` when the plan is not per-seat; `null` treated as flat         |
| `NONE`             | constant                      | Safe fallback with all quotas set to `1` and empty feature/meter maps        |

### `PlanFeatureGuard`

| Method                                            | Description                                                                    |
| ------------------------------------------------- | ------------------------------------------------------------------------------ |
| `hasFeature(String planCode, String featureCode)` | Returns `true` if the feature is enabled; never throws                         |
| `require(String planCode, String featureCode)`    | Throws `PlanFeatureNotAvailableException` if the feature is disabled or absent |

### `PlanFeature`

Record carrying a single feature entry: `code`, `title`, `value` (`"true"`/`"false"` or a number), `description`.

### `PlanFeatureNotAvailableException`

`RuntimeException` thrown by `PlanFeatureGuard.require()`. Carries `featureCode` for targeted
UI upgrade prompts. Maps to HTTP `403 Forbidden`.

### `PlanQuotaGuard`

| Method                                                                              | Description                                                                      |
| ----------------------------------------------------------------------------------- | -------------------------------------------------------------------------------- |
| `withinQuota(String planCode, String metricKey, long current, long requestedDelta)` | Returns `true` if the allowance permits `current + requestedDelta`; never throws |
| `require(String planCode, String metricKey, long current, long requestedDelta)`     | Throws `PlanQuotaExceededException` if the allowance would be exceeded           |

A metric is treated as unlimited when the plan declares no allowance for it, when its
`MeterAllowance.limit()` is `0`, or when `metricKey` is `null`/blank.

### `PlanQuotaExceededException`

`RuntimeException` thrown by `PlanQuotaGuard.require()`. Carries `metricKey`, `current`,
`requestedDelta` and `limit` for targeted UI upgrade prompts. Maps to HTTP `402 Payment Required`.

## Customization

All auto-configured beans are guarded by `@ConditionalOnMissingBean`. Declare your own bean
to override any of them:

```java
// Custom RestTemplate with auth headers and timeouts
@Bean("entitlementBillingPlanRestTemplate")
public RestTemplate entitlementBillingPlanRestTemplate() {
    RestTemplate rt = new RestTemplate();
    rt.getInterceptors().add(new BearerTokenInterceptor(internalApiToken));
    // configure timeouts, error handler, etc.
    return rt;
}

// Custom PlanResolver (e.g. to add metrics)
@Bean
public PlanResolver planResolver(
        @Qualifier("entitlementBillingPlanRestTemplate") RestTemplate rt,
        @Value("${iqkv.billing.service-url}") String url) {
    return new MeteredPlanResolver(rt, url, meterRegistry);
}

// Custom PlanFeatureGuard (e.g. to add audit logging)
@Bean
public PlanFeatureGuard planFeatureGuard(PlanResolver planResolver) {
    return new AuditingPlanFeatureGuard(planResolver, auditService);
}

// Custom PlanQuotaGuard (e.g. to add audit logging)
@Bean
public PlanQuotaGuard planQuotaGuard(PlanResolver planResolver) {
    return new AuditingPlanQuotaGuard(planResolver, auditService);
}
```

## Publishing to Maven Central

Releases are published automatically via the
[`publish-maven-central`](.github/workflows/publish-maven-central.yml) GitHub Actions workflow,
which is triggered when a GitHub Release is created from the `maven-central` branch.

The workflow:

1. Checks out the source at the release tag
2. Strips the `-SNAPSHOT` suffix from the POM version
3. Runs `mvn clean verify` to confirm the build passes
4. Deploys with `mvn clean deploy -P maven-central`, which attaches sources, Javadoc, and
   GPG-signs all artifacts before uploading to OSSRH (Sonatype Central)

Required GitHub secrets: `GPG_PRIVATE_KEY`, `GPG_PASSPHRASE`, `OSSRH_USERNAME`, `OSSRH_TOKEN`.

## Development

```bash
# Build and install to local Maven repository
./mvnw clean install -Dcheckstyle.skip=true

# Build with checkstyle
./mvnw clean install

# Deploy to local Maven repository only (skip Central upload)
./mvnw clean deploy -DskipRemoteStaging=true
```
