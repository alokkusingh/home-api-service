package com.alok.home.test;

import com.alok.home.commons.security.HomeAuthTokenInterceptor;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class HomeApiIntegrationReportSenderTest {

    private static final String AUTH_TOKEN_URL = "http://home-auth.test/token/generate";
    private static final String EMAIL_REPORT_URL = "http://home-email.test/send/integration-report";
    private static final String CLIENT_ID = "report-client";
    private static final String CLIENT_SECRET = "secret-for-test-only";
    private static final String EMAIL_SCOPE = "home_api_ro";

    @Test
    void springCanConstructTheProfileEnabledReportSender() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.getEnvironment().setActiveProfiles("integration-readonly");
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                "email.token.issuer", "home-stack-auth",
                "email.token.url", AUTH_TOKEN_URL,
                "email.token.scope", EMAIL_SCOPE,
                "email.token.audience", "home-stack-email",
                "email.url", "http://home-email.test/send",
                "email.token.client-id", CLIENT_ID,
                "email.token.client-secret", CLIENT_SECRET,
                "home-api.integration-readonly.report.to", "test@example.com")));
        context.register(HomeApiIntegrationReportSender.class);

        try {
            context.refresh();
            assertNotNull(context.getBean(HomeApiIntegrationReportSender.class));
        } finally {
            context.close();
        }
    }

    @Test
    void configuresTheSharedHomeAuthTokenInterceptor() {
        RestTemplate restTemplate = HomeApiIntegrationReportSender.createEmailRestTemplate(
                "home-stack-auth", AUTH_TOKEN_URL, EMAIL_SCOPE, "home-stack-email",
                CLIENT_ID, CLIENT_SECRET);

        assertTrue(restTemplate.getInterceptors().stream()
                .anyMatch(HomeAuthTokenInterceptor.class::isInstance));
    }

    @Test
    void exchangesConfiguredHomeAuthTokenBeforeSendingReport() throws Exception {
        AtomicReference<Map<String, String>> tokenHeaders = new AtomicReference<>();
        HttpServer authServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        authServer.createContext("/token/generate", exchange -> {
            tokenHeaders.set(Map.of(
                    "authorization", exchange.getRequestHeaders().getFirst("Authorization"),
                    "scope", exchange.getRequestHeaders().getFirst("scope"),
                    "audience", exchange.getRequestHeaders().getFirst("audience"),
                    "grant-type", exchange.getRequestHeaders().getFirst("grant-type")));
            byte[] response = "{\"accessToken\":\"test-access-token\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        authServer.start();

        try {
            String tokenUrl = "http://127.0.0.1:" + authServer.getAddress().getPort() + "/token/generate";
            RestTemplate restTemplate = HomeApiIntegrationReportSender.createEmailRestTemplate(
                    "home-stack-auth", tokenUrl, EMAIL_SCOPE, "home-stack-email", CLIENT_ID, CLIENT_SECRET);
            MockRestServiceServer emailServer = MockRestServiceServer.createServer(restTemplate);
            emailServer.expect(requestTo(EMAIL_REPORT_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", "Bearer test-access-token"))
                    .andExpect(header("issuer", "home-stack-auth"))
                    .andExpect(header("client-id", CLIENT_ID))
                    .andExpect(header("scope", EMAIL_SCOPE))
                    .andRespond(withSuccess());

            HomeApiIntegrationReportSender sender = new HomeApiIntegrationReportSender(
                    restTemplate, EMAIL_REPORT_URL, EMAIL_SCOPE, "alok.ku.singh@gmail.com");
            sender.sendReport(List.of(), List.of(), 90, true, null, null, 123);
            emailServer.verify();

            assertEquals("Basic " + Base64.getEncoder().encodeToString(
                    (CLIENT_ID + ":" + CLIENT_SECRET).getBytes(StandardCharsets.UTF_8)),
                    tokenHeaders.get().get("authorization"));
            assertEquals(EMAIL_SCOPE, tokenHeaders.get().get("scope"));
            assertEquals("home-stack-email", tokenHeaders.get().get("audience"));
            assertEquals("client_credentials", tokenHeaders.get().get("grant-type"));
        } finally {
            authServer.stop(0);
        }
    }

    @Test
    void sendsStructuredReportUsingHomeAuthClientHeaders() {
        RestTemplate restTemplate = restTemplateWithHomeAuthHeaders();
        MockRestServiceServer server = MockRestServiceServer.createServer(restTemplate);

        server.expect(requestTo(EMAIL_REPORT_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-access-token"))
                .andExpect(header("issuer", "home-stack-auth"))
                .andExpect(header("scope", EMAIL_SCOPE))
                .andExpect(header("client-id", CLIENT_ID))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("\"to\":\"alok.ku.singh@gmail.com\""),
                        org.hamcrest.Matchers.containsString("\"result\":\"PASSED\""),
                        org.hamcrest.Matchers.containsString("\"minimumPassPercentage\":90"),
                        org.hamcrest.Matchers.containsString("\"endpoint\":\"GET /home/api/actuator/health/liveness\""),
                        org.hamcrest.Matchers.containsString("\"reason\":\"Actuator endpoints are intentionally excluded from this integration run\""),
                        org.hamcrest.Matchers.containsString("\"endpointAndParameters\":\"/home/api/expense?year=2024\""),
                        org.hamcrest.Matchers.containsString("\"expected\":\"HTTP 200\""),
                        org.hamcrest.Matchers.containsString("\"passed\":true"))))
                .andRespond(withSuccess());

        HomeApiIntegrationReportSender sender = new HomeApiIntegrationReportSender(
                restTemplate, EMAIL_REPORT_URL,
                EMAIL_SCOPE,
                "alok.ku.singh@gmail.com");
        sender.sendReport(List.of(new HomeApiIntegrationCheck(
                        "API endpoint response", "GET", "/home/api/expense?year=2024",
                        "HTTP 200", "HTTP 200", true)),
                List.of(new HomeApiIntegrationReportRequest.SkippedEndpoint(
                        "GET /home/api/actuator/health/liveness",
                        "Actuator endpoints are intentionally excluded from this integration run")),
                90, true, null, null, 123);

        server.verify();
    }

    @Test
    void failureReportOmitsExceptionMessages() {
        RestTemplate restTemplate = restTemplateWithHomeAuthHeaders();
        MockRestServiceServer server = MockRestServiceServer.createServer(restTemplate);
        server.expect(requestTo(EMAIL_REPORT_URL))
                .andExpect(header("Authorization", "Bearer test-access-token"))
                .andExpect(header("issuer", "home-stack-auth"))
                .andExpect(header("client-id", CLIENT_ID))
                .andExpect(content().string(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("\"result\":\"FAILED\""),
                        org.hamcrest.Matchers.containsString("\"failureStage\":\"HTTP endpoint checks\""),
                        org.hamcrest.Matchers.containsString("\"failureType\":\"IllegalStateException\""),
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("private failure detail")))))
                .andRespond(withSuccess());

        HomeApiIntegrationReportSender sender = new HomeApiIntegrationReportSender(
                restTemplate, EMAIL_REPORT_URL,
                EMAIL_SCOPE,
                "alok.ku.singh@gmail.com");
        sender.sendReport(List.of(new HomeApiIntegrationCheck(
                "API endpoint response", "GET", "/home/api/expense",
                "HTTP 200", "HTTP 500", false)), List.of(), 90, false,
                "HTTP endpoint checks", "IllegalStateException", 456);

        server.verify();
    }

    private static RestTemplate restTemplateWithHomeAuthHeaders() {
        RestTemplate restTemplate = new RestTemplate();
        ClientHttpRequestInterceptor homeAuthHeaders = (request, body, execution) -> {
            request.getHeaders().setBearerAuth("test-access-token");
            request.getHeaders().set("issuer", "home-stack-auth");
            request.getHeaders().set("client-id", CLIENT_ID);
            return execution.execute(request, body);
        };
        restTemplate.getInterceptors().add(homeAuthHeaders);
        return restTemplate;
    }
}