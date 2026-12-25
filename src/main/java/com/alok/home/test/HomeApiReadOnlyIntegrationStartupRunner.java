package com.alok.home.test;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Component
@Profile("integration-readonly")
public class HomeApiReadOnlyIntegrationStartupRunner implements ApplicationRunner {

    private static final Set<Integer> OK = Set.of(200);
    private static final Set<Integer> OK_OR_EMPTY = Set.of(200, 204);
    private static final Set<Integer> OK_OR_NOT_FOUND = Set.of(200, 404);

    private final DataSource dataSource;
    private final RestTemplate restTemplate = new RestTemplate();
    private final ConfigurableApplicationContext applicationContext;
    private final HomeApiIntegrationReportSender reportSender;
    private final String databaseUsername;
    private final String expectedJdbcUrl;
    private final String hibernateDdlAuto;
    private final boolean flywayEnabled;
    private final boolean allowRoot;
    private final int minimumPassPercentage;
    private final String contextPath;
    private final int serverPort;
    private final List<String> failures = new ArrayList<>();
    private final List<HomeApiIntegrationCheck> checks = new ArrayList<>();
    private final List<HomeApiIntegrationReportRequest.SkippedEndpoint> skippedEndpoints = new ArrayList<>();
    private int passedChecks;
    private int totalEndpointChecks;

    public HomeApiReadOnlyIntegrationStartupRunner(
            DataSource dataSource,
            ConfigurableApplicationContext applicationContext,
            HomeApiIntegrationReportSender reportSender,
            @Value("${spring.datasource.username}") String databaseUsername,
            @Value("${home-api.integration-readonly.expected-jdbc-url}") String expectedJdbcUrl,
            @Value("${spring.jpa.hibernate.ddl-auto}") String hibernateDdlAuto,
            @Value("${spring.flyway.enabled:false}") boolean flywayEnabled,
            @Value("${home-api.integration-readonly.allow-root:false}") boolean allowRoot,
            @Value("${home-api.integration-readonly.minimum-pass-percentage:90}") int minimumPassPercentage,
            @Value("${server.servlet.context-path:/}") String contextPath,
            @Value("${server.port:8081}") int serverPort
    ) {
        this.dataSource = dataSource;
        this.applicationContext = applicationContext;
        this.reportSender = reportSender;
        this.databaseUsername = databaseUsername;
        this.expectedJdbcUrl = expectedJdbcUrl;
        this.hibernateDdlAuto = hibernateDdlAuto;
        this.flywayEnabled = flywayEnabled;
        this.allowRoot = allowRoot;
        this.minimumPassPercentage = validateMinimumPassPercentage(minimumPassPercentage);
        this.contextPath = "/".equals(contextPath) ? ""
                : contextPath.endsWith("/") ? contextPath.substring(0, contextPath.length() - 1) : contextPath;
        this.serverPort = serverPort;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        long startedAt = System.nanoTime();
        String checkStage = "read-only datasource validation";
        boolean reportAttempted = false;
        try {
            verifyReadOnlyDatabase();
            checkStage = "HTTP endpoint checks";
            runEndpointChecks();
            boolean endpointThresholdMet = meetsMinimumPassPercentage(
                    passedChecks, totalEndpointChecks, minimumPassPercentage);
            String endpointResults = endpointResultsSummary();
            if (!endpointThresholdMet) {
                IllegalStateException failure = new IllegalStateException(
                        "Home API integration checks failed: " + endpointResults
                                + "; minimum " + minimumPassPercentage + "% required; "
                                + String.join(", ", failures));
                reportAttempted = true;
                try {
                    reportSender.sendReport(checks, skippedEndpoints, minimumPassPercentage,
                            false, checkStage, failure.getClass().getSimpleName(),
                            elapsedMillis(startedAt));
                } catch (RuntimeException mailFailure) {
                    failure.addSuppressed(new IllegalStateException(
                            "Integration report submission failed: " + mailFailure.getClass().getSimpleName()));
                }
                throw failure;
            }
            reportAttempted = true;
            reportSender.sendReport(checks, skippedEndpoints, minimumPassPercentage,
                    true, null, null, elapsedMillis(startedAt));
            System.out.printf("Home API integration checks passed: %s; database writes disabled.%n", endpointResults);
        } catch (Exception exception) {
            if (!reportAttempted) {
                try {
                    reportAttempted = true;
                    reportSender.sendReport(checks, skippedEndpoints, minimumPassPercentage,
                            false, checkStage, exception.getClass().getSimpleName(),
                            elapsedMillis(startedAt));
                } catch (RuntimeException mailFailure) {
                    exception.addSuppressed(new IllegalStateException(
                            "Integration report submission failed: " + mailFailure.getClass().getSimpleName()));
                }
            }
            throw exception;
        } finally {
            applicationContext.close();
        }
    }

    private long elapsedMillis(long startedAt) {
        return (System.nanoTime() - startedAt) / 1_000_000;
    }

    static boolean isSafeHibernateDdlMode(String ddlMode) {
        return ddlMode != null
                && ("none".equalsIgnoreCase(ddlMode.trim()) || "validate".equalsIgnoreCase(ddlMode.trim()));
    }

    static boolean isAllowedDatabaseUsername(String username, boolean allowRoot) {
        return username != null
                && !username.isBlank()
                && (allowRoot || !"root".equalsIgnoreCase(username.trim()));
    }

    static int validateMinimumPassPercentage(int minimumPassPercentage) {
        if (minimumPassPercentage < 0 || minimumPassPercentage > 100) {
            throw new IllegalArgumentException("Minimum pass percentage must be between 0 and 100");
        }
        return minimumPassPercentage;
    }

    static boolean meetsMinimumPassPercentage(int passed, int total, int minimumPassPercentage) {
        validateMinimumPassPercentage(minimumPassPercentage);
        return total > 0 && passed >= 0 && passed <= total
                && (long) passed * 100 >= (long) total * minimumPassPercentage;
    }

    static boolean isActuatorEndpoint(String path) {
        if (path == null) {
            return false;
        }
        String pathOnly = path.split("\\?", 2)[0];
        return pathOnly.endsWith("/actuator") || pathOnly.contains("/actuator/");
    }

    private void verifyReadOnlyDatabase() throws SQLException {
        try {
            if (!isAllowedDatabaseUsername(databaseUsername, allowRoot)) {
                throw new IllegalStateException("A non-root database account is required unless the root opt-in is enabled");
            }
            if (!isSafeHibernateDdlMode(hibernateDdlAuto) || flywayEnabled) {
                throw new IllegalStateException("The integration profile must disable Hibernate DDL or validate only and keep Flyway disabled");
            }

            try (Connection connection = dataSource.getConnection()) {
                String actualJdbcUrl = connection.getMetaData().getURL();
                if (!actualJdbcUrl.startsWith(expectedJdbcUrl)) {
                    throw new IllegalStateException("The integration datasource is not connected to its expected MySQL URL");
                }
                if (!"home-stack".equalsIgnoreCase(connection.getCatalog())) {
                    throw new IllegalStateException("The integration datasource is not connected to the home-stack schema");
                }
                if (!connection.isReadOnly()) {
                    throw new IllegalStateException("The integration datasource connection is not read-only");
                }
            }
            checks.add(new HomeApiIntegrationCheck(
                    "Read-only datasource safeguards", "STARTUP",
                    "MySQL schema home-stack; no HTTP endpoint or parameters",
                    "non-root user unless root opt-in is enabled; read-only connection; Hibernate DDL mode "
                            + hibernateDdlAuto + "; Flyway disabled",
                    "All datasource safeguards passed", true));
        } catch (SQLException | RuntimeException exception) {
            checks.add(new HomeApiIntegrationCheck(
                    "Read-only datasource safeguards", "STARTUP",
                    "MySQL schema home-stack; no HTTP endpoint or parameters",
                    "non-root user unless root opt-in is enabled; read-only connection; Hibernate DDL mode "
                            + hibernateDdlAuto + "; Flyway disabled",
                    "Not verified (" + exception.getClass().getSimpleName() + ")", false));
            throw exception;
        }
        System.out.println("PASS | datasource | expected home-stack MySQL URL, schema, and read-only connection");
    }

    private void runEndpointChecks() {
        String basePath = contextPath;
        checkGet(basePath + "/actuator/health/liveness", MediaType.APPLICATION_JSON, OK);
        checkGet(basePath + "/actuator/health/readiness", MediaType.APPLICATION_JSON, OK);

        checkGet(basePath + "/bank/transactions", MediaType.APPLICATION_JSON, OK);
        checkGet(basePath + "/bank/transactions?statementFileName=__integration_probe__", MediaType.APPLICATION_JSON, OK);
        checkGet(basePath + "/bank/transactions/1", MediaType.APPLICATION_JSON, OK_OR_NOT_FOUND);
        checkGet(basePath + "/bank/salary/bycompany", MediaType.APPLICATION_JSON, OK);
        check("GET", basePath + "/cache/evict-all", MediaType.APPLICATION_JSON, Set.of(202));

        checkGet(basePath + "/expense", MediaType.APPLICATION_JSON, OK);
        checkGet(basePath + "/expense?yearMonth=current_month", MediaType.APPLICATION_JSON, OK);
        checkGet(basePath + "/expense?year=2024&category=__integration_probe__", MediaType.APPLICATION_JSON, OK);
        checkGet(basePath + "/expense/categories/names", MediaType.APPLICATION_JSON, OK_OR_EMPTY);
        checkGet(basePath + "/expense/months", MediaType.APPLICATION_JSON, OK_OR_EMPTY);
        checkGet(basePath + "/expense/monthly/categories/__integration_probe__", MediaType.APPLICATION_JSON, OK_OR_NOT_FOUND);
        checkGet(basePath + "/expense/sum_by_category_month?yearMonth=2024-06", MediaType.APPLICATION_JSON, OK);
        checkGet(basePath + "/expense/sum_by_category_year?year=2024", MediaType.APPLICATION_JSON, OK);
        checkGet(basePath + "/expense/sum_by_month?year=2024", MediaType.APPLICATION_JSON, OK);
        checkGet(basePath + "/expense/sum_by_year?year=2024", MediaType.APPLICATION_JSON, OK);
        checkGet(basePath + "/expense/current_month_by_day", MediaType.APPLICATION_JSON, OK);

        checkGet(basePath + "/family/members", MediaType.APPLICATION_JSON, OK);
        checkGet(basePath + "/family/members/__integration_member_not_found__", MediaType.APPLICATION_JSON, Set.of(200, 404));

        checkGet(basePath + "/investment/all", MediaType.APPLICATION_JSON, OK_OR_EMPTY);
        checkGet(basePath + "/investment/all", MediaType.APPLICATION_PROTOBUF, OK_OR_EMPTY);
        checkGet(basePath + "/investment/return", MediaType.APPLICATION_JSON, OK);
        checkGet(basePath + "/investment/return", MediaType.APPLICATION_PROTOBUF, OK);
        checkGet(basePath + "/investment/month/2024-06", MediaType.APPLICATION_JSON, OK_OR_NOT_FOUND);
        checkGet(basePath + "/investment/month/2024-06", MediaType.APPLICATION_PROTOBUF, OK_OR_NOT_FOUND);
        checkGet(basePath + "/investment/year/2024", MediaType.APPLICATION_JSON, OK_OR_NOT_FOUND);
        checkGet(basePath + "/investment/head/Equity", MediaType.APPLICATION_JSON, OK_OR_NOT_FOUND);
        checkGet(basePath + "/investment/head/Equity", MediaType.APPLICATION_PROTOBUF, OK_OR_NOT_FOUND);

        checkGet(basePath + "/medical/timeline/1", MediaType.APPLICATION_JSON, OK);
        checkGet(basePath + "/medical/trends?entityId=1&metricId=1", MediaType.APPLICATION_JSON, OK);
        checkGet(basePath + "/odion/transactions", MediaType.APPLICATION_JSON, OK_OR_EMPTY);
        checkGet(basePath + "/odion/transactions/ODION", MediaType.APPLICATION_JSON, OK_OR_NOT_FOUND);
        checkGet(basePath + "/odion/accounts", MediaType.APPLICATION_JSON, OK_OR_EMPTY);
        checkGet(basePath + "/odion/monthly/transaction", MediaType.APPLICATION_JSON, OK_OR_EMPTY);
        checkGet(basePath + "/summary/monthly", MediaType.APPLICATION_JSON, OK);
        checkGet(basePath + "/summary/monthly?lastXMonths=3&sinceMonth=2024-01", MediaType.APPLICATION_JSON, OK);
        checkGet(basePath + "/tax/all", MediaType.APPLICATION_JSON, OK_OR_EMPTY);
        checkGet(basePath + "/timeline/family", MediaType.APPLICATION_JSON, OK_OR_EMPTY);
        checkGet(basePath + "/timeline/events", MediaType.APPLICATION_JSON, OK_OR_EMPTY);
        checkGet(basePath + "/timeline/events/1", MediaType.APPLICATION_JSON, Set.of(200, 204));

        checkGet(basePath + "/expense?year=not-a-year", MediaType.APPLICATION_JSON, Set.of(400));
        checkGet(basePath + "/expense/sum_by_category_month?yearMonth=invalid", MediaType.APPLICATION_JSON, Set.of(400));
        checkGet(basePath + "/odion/transactions/NOT_AN_ACCOUNT", MediaType.APPLICATION_JSON, Set.of(400));
        checkGet(basePath + "/investment/month/not-a-month", MediaType.APPLICATION_JSON, Set.of(400));
        check("POST", basePath + "/bank/transactions", MediaType.APPLICATION_JSON, Set.of(405));
    }

    private void checkGet(String path, MediaType accept, Set<Integer> expectedStatuses) {
        check("GET", path, accept, expectedStatuses);
    }

    private void check(String method, String path, MediaType accept, Set<Integer> expectedStatuses) {
        if (isActuatorEndpoint(path)) {
            skippedEndpoints.add(new HomeApiIntegrationReportRequest.SkippedEndpoint(
                    method + " " + path,
                    "Actuator endpoints are intentionally excluded from this integration run"));
            System.out.printf("SKIP | %s %s | actuator endpoints are excluded%n", method, path);
            return;
        }
        totalEndpointChecks++;
        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(List.of(accept));
        int status;
        try {
            ResponseEntity<Void> response = restTemplate.exchange(
                    "http://localhost:" + serverPort + path,
                    HttpMethod.valueOf(method),
                    new HttpEntity<>(headers),
                    Void.class
            );
            status = response.getStatusCode().value();
        } catch (HttpStatusCodeException exception) {
            status = exception.getStatusCode().value();
        } catch (RestClientException exception) {
            status = 0;
        }

        if (expectedStatuses.contains(status)) {
            passedChecks++;
            checks.add(new HomeApiIntegrationCheck(
                    "API endpoint response", method, path, expectedStatusText(expectedStatuses),
                    actualStatusText(status), true));
            System.out.printf("PASS | %s %s | HTTP %d%n", method, path, status);
        } else {
            String failure = method + " " + path + " returned HTTP " + status;
            failures.add(failure);
            checks.add(new HomeApiIntegrationCheck(
                    "API endpoint response", method, path, expectedStatusText(expectedStatuses),
                    actualStatusText(status), false));
            System.out.printf("FAIL | %s | expected %s%n", failure, expectedStatuses);
        }
    }

    private String endpointResultsSummary() {
        double passPercentage = totalEndpointChecks == 0
                ? 0.0
                : 100.0 * passedChecks / totalEndpointChecks;
        return String.format(java.util.Locale.ROOT, "%d/%d endpoint checks passed (%.1f%%)",
                passedChecks, totalEndpointChecks, passPercentage);
    }

    private String expectedStatusText(Set<Integer> expectedStatuses) {
        return "HTTP " + expectedStatuses.stream().sorted().map(String::valueOf)
                .collect(java.util.stream.Collectors.joining(" or "));
    }

    private String actualStatusText(int status) {
        return status == 0 ? "No HTTP response (transport failure)" : "HTTP " + status;
    }
}