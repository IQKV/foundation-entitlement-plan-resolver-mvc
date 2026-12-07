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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PlanQuotaGuardTest {

  private static final String PLAN_CODE = "pro-monthly";
  private static final String METRIC = "catalog.venues";

  private PlanResolver planResolver;
  private PlanQuotaGuard guard;

  @BeforeEach
  void setUp() {
    planResolver = mock(PlanResolver.class);
    guard = new PlanQuotaGuard(planResolver);
  }

  private void planWithMeter(final String metricKey, final long limit) {
    final Map<String, MeterAllowance> meters =
        Map.of(metricKey, new MeterAllowance("COUNT", limit, "MONTH"));
    when(planResolver.resolveEntitlement(PLAN_CODE))
        .thenReturn(new PlanEntitlement(5, 5, Collections.emptyMap(), "FLAT", meters));
  }

  private void planWithoutMeters() {
    when(planResolver.resolveEntitlement(PLAN_CODE))
        .thenReturn(new PlanEntitlement(5, 5, Collections.emptyMap(), "FLAT", Collections.emptyMap()));
  }

  @Test
  void withinQuota_allowsWhenMetricNotDeclared() {
    planWithoutMeters();
    assertThat(guard.withinQuota(PLAN_CODE, METRIC, 1_000, 1)).isTrue();
  }

  @Test
  void withinQuota_allowsWhenLimitIsZero() {
    planWithMeter(METRIC, 0);
    assertThat(guard.withinQuota(PLAN_CODE, METRIC, 1_000, 1)).isTrue();
  }

  @Test
  void withinQuota_allowsWithinLimit() {
    planWithMeter(METRIC, 10);
    assertThat(guard.withinQuota(PLAN_CODE, METRIC, 8, 1)).isTrue();
  }

  @Test
  void withinQuota_allowsExactlyAtLimit() {
    planWithMeter(METRIC, 10);
    assertThat(guard.withinQuota(PLAN_CODE, METRIC, 9, 1)).isTrue();
  }

  @Test
  void withinQuota_deniesOverLimit() {
    planWithMeter(METRIC, 10);
    assertThat(guard.withinQuota(PLAN_CODE, METRIC, 10, 1)).isFalse();
  }

  @Test
  void withinQuota_allowsNegativeDelta() {
    planWithMeter(METRIC, 10);
    assertThat(guard.withinQuota(PLAN_CODE, METRIC, 10, -1)).isTrue();
  }

  @Test
  void withinQuota_treatsBlankMetricAsUnmetered() {
    assertThat(guard.withinQuota(PLAN_CODE, "  ", 1_000, 1)).isTrue();
  }

  @Test
  void withinQuota_treatsUnknownPlanAsUnmetered() {
    when(planResolver.resolveEntitlement("unknown")).thenReturn(PlanEntitlement.NONE);
    assertThat(guard.withinQuota("unknown", METRIC, 1_000, 1)).isTrue();
  }

  @Test
  void require_doesNotThrowWhenWithinLimit() {
    planWithMeter(METRIC, 10);
    guard.require(PLAN_CODE, METRIC, 8, 1);
  }

  @Test
  void require_doesNotThrowWhenUnmetered() {
    planWithoutMeters();
    guard.require(PLAN_CODE, METRIC, 1_000, 1);
  }

  @Test
  void require_throwsWithPayloadWhenOverLimit() {
    planWithMeter(METRIC, 10);
    assertThatThrownBy(() -> guard.require(PLAN_CODE, METRIC, 10, 1))
        .isInstanceOf(PlanQuotaExceededException.class)
        .hasMessageContaining(METRIC)
        .satisfies(ex -> {
          final PlanQuotaExceededException quota = (PlanQuotaExceededException) ex;
          assertThat(quota.getMetricKey()).isEqualTo(METRIC);
          assertThat(quota.getCurrent()).isEqualTo(10);
          assertThat(quota.getRequestedDelta()).isEqualTo(1);
          assertThat(quota.getLimit()).isEqualTo(10);
        });
  }
}
