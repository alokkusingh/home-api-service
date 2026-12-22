package com.alok.home.audit;

import com.alok.home.commons.audit.client.AuditEventClient;
import com.alok.home.commons.audit.model.AuditEventCategory;
import com.alok.home.commons.audit.model.AuditEventRequest;
import com.alok.home.commons.audit.model.AuditOutcome;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

@Component
public class ApiAuditInterceptor implements HandlerInterceptor {

    private final AuditEventClient auditEventClient;

    public ApiAuditInterceptor(AuditEventClient auditEventClient) {
        this.auditEventClient = auditEventClient;
    }

    @Override
    public void afterCompletion(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler,
            Exception exception
    ) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String actor = authentication == null || !authentication.isAuthenticated()
                ? "anonymous"
                : authentication.getName();
        Object bestMatchingPattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String requestPath = bestMatchingPattern == null
                ? "/unmatched"
                : bestMatchingPattern.toString();
        int statusCode = response.getStatus();
        boolean failed = exception != null || statusCode >= 400;

        auditEventClient.record(new AuditEventRequest(
                actor,
                AuditEventCategory.API_CALL,
                "home-api-service",
                request.getMethod() + " " + requestPath,
                request.getMethod(),
                requestPath,
                failed ? AuditOutcome.FAILURE : AuditOutcome.SUCCESS,
                statusCode
        ));
    }
}