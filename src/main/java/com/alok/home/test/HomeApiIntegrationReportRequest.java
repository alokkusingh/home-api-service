package com.alok.home.test;

import java.util.List;

public record HomeApiIntegrationReportRequest(
        String to,
        String subject,
        String result,
        List<HomeApiIntegrationCheck> checks,
        List<SkippedEndpoint> skippedEndpoints,
        Integer minimumPassPercentage,
        String failureStage,
        String failureType,
        long elapsedMillis
) {
    public record SkippedEndpoint(String endpoint, String reason) {
    }
}