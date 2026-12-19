package com.brickroad.starcreator_webservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig {

    private final CorsProperties corsProperties;
    private final ApiAccessInterceptor apiAccessInterceptor;

    public WebConfig(CorsProperties corsProperties, ApiAccessInterceptor apiAccessInterceptor) {
        this.corsProperties = corsProperties;
        this.apiAccessInterceptor = apiAccessInterceptor;
    }

    @Bean
    public WebMvcConfigurer corsConfigurer() {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(apiAccessInterceptor).addPathPatterns("/api/**");
            }

            @Override
            public void addCorsMappings(CorsRegistry registry) {
                registry.addMapping("/api/**")
                        .allowedOrigins(corsProperties.getAllowedOrigins().split(","))
                        .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                        .allowedHeaders("*")
                        .exposedHeaders("X-RateLimit-Limit", "X-RateLimit-Remaining", "Retry-After")
                        .allowCredentials(true);
            }
        };
    }
}
