package com.example.dbaseproject.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final AdminPasswordInterceptor adminPasswordInterceptor;

    public WebMvcConfig(AdminPasswordInterceptor adminPasswordInterceptor) {
        this.adminPasswordInterceptor = adminPasswordInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(adminPasswordInterceptor)
                .addPathPatterns("/api/staff/**", "/api/config/email-template");
    }
}
