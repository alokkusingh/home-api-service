package com.alok.home.test;

import com.alok.home.commons.security.HomeAuthTokenInterceptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.List;

@Component
@Profile("integration-readonly")
public class HomeApiIntegrationReportSender {

    private final RestTemplate restTemplate;
    private final String emailReportUrl;
    private final String emailScope;
    private final String recipient;

    @Autowired
    public HomeApiIntegrationReportSender(
            @Value("${email.token.issuer}") String tokenIssuer,
            @Value("${email.token.url}") String tokenUrl,
            @Value("${email.token.scope}") String tokenScope,
            @Value("${email.token.audience}") String tokenAudience,
            @Value("${email.url}") String emailUrl,
            @Value("${email.token.client-id}") String clientId,
            @Value("${email.token.client-secret}") String clientSecret,
            @Value("${home-api.integration-readonly.report.to}") String recipient
    ) {
        this(createEmailRestTemplate(tokenIssuer, tokenUrl, tokenScope, tokenAudience, clientId, clientSecret),
                integrationReportUrl(emailUrl), tokenScope, recipient);
    }

    HomeApiIntegrationReportSender(
            RestTemplate restTemplate,
            String emailReportUrl,
            String emailScope,
            String recipient
    ) {
        this.restTemplate = restTemplate;
        this.emailReportUrl = emailReportUrl;
        this.emailScope = emailScope;
        this.recipient = recipient;
    }

    static RestTemplate createEmailRestTemplate(
            String tokenIssuer,
            String tokenUrl,
            String tokenScope,
            String tokenAudience,
            String clientId,
            String clientSecret
    ) {
        RestTemplate restTemplate = new RestTemplate();
        restTemplate.getInterceptors().add(new HomeAuthTokenInterceptor(
                tokenIssuer, tokenUrl, tokenScope, tokenAudience, clientId, clientSecret));
        return restTemplate;
    }

    private static String integrationReportUrl(String emailUrl) {
        return emailUrl.endsWith("/") ? emailUrl + "integration-report" : emailUrl + "/integration-report";
    }

    public void sendReport(
            List<HomeApiIntegrationCheck> checks,
            List<HomeApiIntegrationReportRequest.SkippedEndpoint> skippedEndpoints,
            int minimumPassPercentage,
            boolean passed,
            String failureStage,
            String failureType,
            long elapsedMillis
    ) {
        String result = passed ? "PASSED" : "FAILED";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        headers.set("scope", emailScope);

        HomeApiIntegrationReportRequest request = new HomeApiIntegrationReportRequest(
                recipient,
                "Home API integration checks: " + result,
                result,
                checks,
                skippedEndpoints,
                minimumPassPercentage,
                failureStage,
                failureType,
                elapsedMillis
        );
        ResponseEntity<Void> response = restTemplate.exchange(
                emailReportUrl, HttpMethod.POST, new HttpEntity<>(request, headers), Void.class);
        if (!response.getStatusCode().is2xxSuccessful()) {
            throw new IllegalStateException("Email service rejected the integration report with HTTP " +
                    response.getStatusCode().value());
        }
        System.out.printf("Integration report accepted by email service: HTTP %d%n", response.getStatusCode().value());
    }

}