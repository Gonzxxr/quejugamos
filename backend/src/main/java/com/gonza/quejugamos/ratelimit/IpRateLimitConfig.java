package com.gonza.quejugamos.ratelimit;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;

/** Pone el limite por IP primero en la cadena, antes que Spring Security (D-35). Solo en la API. */
@Configuration
@Profile("web")
public class IpRateLimitConfig {

    @Bean
    FilterRegistrationBean<IpRateLimitFilter> ipRateLimitFilter(TokenBucket bucket, IpRateLimitProperties properties) {
        FilterRegistrationBean<IpRateLimitFilter> registration =
                new FilterRegistrationBean<>(new IpRateLimitFilter(bucket, properties));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        registration.addUrlPatterns("/*");
        return registration;
    }
}
