package com.padaria.pixprint.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final WebhookSecurityInterceptor webhookInterceptor;

    public WebConfig(WebhookSecurityInterceptor webhookInterceptor) {
        this.webhookInterceptor = webhookInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(webhookInterceptor)
                .addPathPatterns("/api/webhooks/**");
    }
}