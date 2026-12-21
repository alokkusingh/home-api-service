package com.alok.home.audit;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class ApiAuditConfiguration implements WebMvcConfigurer {

    private final ApiAuditInterceptor apiAuditInterceptor;

    public ApiAuditConfiguration(ApiAuditInterceptor apiAuditInterceptor) {
        this.apiAuditInterceptor = apiAuditInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(apiAuditInterceptor).excludePathPatterns("/actuator/**");
    }
}