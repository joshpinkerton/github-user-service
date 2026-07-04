package com.pinkerton.githubuserservice.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CacheConfig {

    /** Name of the cache holding merged {@code UserResponse} objects keyed by username. */
    public static final String USERS_CACHE = "githubUsers";

    @Bean
    CaffeineCacheManager cacheManager(GitHubProperties properties) {
        GitHubProperties.Cache cache = properties.cache();
        CaffeineCacheManager cacheManager = new CaffeineCacheManager(USERS_CACHE);
        cacheManager.setCaffeine(Caffeine.newBuilder()
                .expireAfterWrite(cache.ttl())
                .maximumSize(cache.maxSize()));
        return cacheManager;
    }
}
