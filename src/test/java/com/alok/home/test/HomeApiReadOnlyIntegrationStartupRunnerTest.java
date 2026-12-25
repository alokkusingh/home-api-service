package com.alok.home.test;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HomeApiReadOnlyIntegrationStartupRunnerTest {

    @Test
    void rejectsRootDatabaseUsernameByDefault() {
        assertFalse(HomeApiReadOnlyIntegrationStartupRunner.isAllowedDatabaseUsername("root", false));
    }

    @Test
    void allowsRootDatabaseUsernameOnlyWhenExplicitlyEnabled() {
        assertTrue(HomeApiReadOnlyIntegrationStartupRunner.isAllowedDatabaseUsername("root", true));
    }

    @Test
    void acceptsNonRootDatabaseUsernameAndRejectsMissingUsername() {
        assertTrue(HomeApiReadOnlyIntegrationStartupRunner.isAllowedDatabaseUsername("integration_reader", false));
        assertFalse(HomeApiReadOnlyIntegrationStartupRunner.isAllowedDatabaseUsername(" ", true));
        assertFalse(HomeApiReadOnlyIntegrationStartupRunner.isAllowedDatabaseUsername(null, true));
    }

    @Test
    void acceptsRunsMeetingConfiguredMinimumPassPercentage() {
        assertTrue(HomeApiReadOnlyIntegrationStartupRunner.meetsMinimumPassPercentage(9, 10, 90));
        assertTrue(HomeApiReadOnlyIntegrationStartupRunner.meetsMinimumPassPercentage(42, 44, 90));
        assertFalse(HomeApiReadOnlyIntegrationStartupRunner.meetsMinimumPassPercentage(8, 10, 90));
        assertFalse(HomeApiReadOnlyIntegrationStartupRunner.meetsMinimumPassPercentage(0, 0, 90));
    }

    @Test
    void rejectsMinimumPassPercentagesOutsideZeroToOneHundred() {
        assertThrows(IllegalArgumentException.class,
                () -> HomeApiReadOnlyIntegrationStartupRunner.validateMinimumPassPercentage(-1));
        assertThrows(IllegalArgumentException.class,
                () -> HomeApiReadOnlyIntegrationStartupRunner.validateMinimumPassPercentage(101));
    }

    @Test
    void identifiesActuatorRoutesAsExcludedFromEndpointChecks() {
        assertTrue(HomeApiReadOnlyIntegrationStartupRunner.isActuatorEndpoint(
                "/home/api/actuator/health/liveness"));
        assertTrue(HomeApiReadOnlyIntegrationStartupRunner.isActuatorEndpoint("/actuator/metrics?tag=x"));
        assertFalse(HomeApiReadOnlyIntegrationStartupRunner.isActuatorEndpoint("/home/api/medical/timeline/1"));
    }

    @Test
    void allowsHibernateModesThatCannotChangeTheSchema() {
        assertTrue(HomeApiReadOnlyIntegrationStartupRunner.isSafeHibernateDdlMode("none"));
        assertTrue(HomeApiReadOnlyIntegrationStartupRunner.isSafeHibernateDdlMode("validate"));
    }

    @Test
    void rejectsHibernateModesThatCanChangeTheSchema() {
        assertFalse(HomeApiReadOnlyIntegrationStartupRunner.isSafeHibernateDdlMode("update"));
        assertFalse(HomeApiReadOnlyIntegrationStartupRunner.isSafeHibernateDdlMode("create"));
        assertFalse(HomeApiReadOnlyIntegrationStartupRunner.isSafeHibernateDdlMode(null));
    }
}