package com.pinkerton.githubuserservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Externalized configuration for the GitHub integration. All values have sensible
 * defaults so the service runs with zero configuration, while remaining tunable per
 * environment (e.g. an optional token to raise the rate limit).
 *
 * @param baseUrl        base URL of the GitHub REST API
 * @param token          optional personal access token; when set, raises the rate
 *                       limit from 60 to 5000 requests/hour. Read from the
 *                       {@code GITHUB_TOKEN} environment variable by default.
 * @param connectTimeout TCP connect timeout for outbound calls
 * @param readTimeout    read timeout for outbound calls
 * @param reposPerPage   page size requested from the repos endpoint (max 100)
 * @param reposMaxPages  safety cap on how many repo pages to fetch per lookup; bounds
 *                       worst-case upstream calls (10 pages × 100 = up to 1000 repos)
 * @param cache          in-memory cache settings
 */
@ConfigurationProperties(prefix = "github")
public record GitHubProperties(
        @DefaultValue("https://api.github.com") String baseUrl,
        String token,
        @DefaultValue("3s") Duration connectTimeout,
        @DefaultValue("5s") Duration readTimeout,
        @DefaultValue("100") int reposPerPage,
        @DefaultValue("10") int reposMaxPages,
        @DefaultValue Cache cache) {

    /**
     * @param ttl     how long a merged user response stays cached
     * @param maxSize maximum number of cached users (bounds memory use)
     */
    public record Cache(
            @DefaultValue("10m") Duration ttl,
            @DefaultValue("1000") long maxSize) {
    }
}
