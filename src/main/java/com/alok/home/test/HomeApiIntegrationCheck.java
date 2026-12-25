package com.alok.home.test;

public record HomeApiIntegrationCheck(
        String test,
        String method,
        String endpointAndParameters,
        String expected,
        String actual,
        boolean passed
) {
}