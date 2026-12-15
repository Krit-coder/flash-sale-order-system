package com.krit.flashsale.gateway.config;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;

@Configuration
public class RateLimiterConfig {

    /**
     * Each key gets its own token bucket.
     * Uses the X-User-Id header; falls back to the client IP.
     * (In production: the user id from a validated JWT, since a plain header can be faked.)
     */
    @Bean
    public KeyResolver userKeyResolver() {
        return exchange -> {
            String userId = exchange.getRequest().getHeaders().getFirst("X-User-Id");
            if (userId != null && !userId.isBlank()) {
                return Mono.just("user:" + userId);
            }
            InetSocketAddress address = exchange.getRequest().getRemoteAddress();
            String ip = address != null ? address.getAddress().getHostAddress() : "unknown";
            return Mono.just("ip:" + ip);
        };
    }
}