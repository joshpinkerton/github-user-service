package com.pinkerton.githubuserservice.service;

import com.pinkerton.githubuserservice.api.dto.UserResponse;
import com.pinkerton.githubuserservice.client.GitHubApi;
import com.pinkerton.githubuserservice.client.dto.GitHubRepo;
import com.pinkerton.githubuserservice.client.dto.GitHubUser;
import com.pinkerton.githubuserservice.config.CacheConfig;
import com.pinkerton.githubuserservice.config.GitHubProperties;
import com.pinkerton.githubuserservice.service.exception.GitHubRateLimitException;
import com.pinkerton.githubuserservice.service.exception.GitHubUnavailableException;
import com.pinkerton.githubuserservice.service.exception.UserNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Orchestrates the two GitHub calls (profile + repositories), merges them via
 * {@link UserMapper}, and caches the result per username to stay within GitHub's rate
 * limit. Upstream HTTP failures are translated into domain exceptions so the web layer
 * can map them to meaningful status codes.
 */
@Slf4j
@Service
public class GitHubUserService {

    private final GitHubApi gitHubApi;
    private final UserMapper userMapper;
    private final int reposPerPage;
    private final int reposMaxPages;

    public GitHubUserService(GitHubApi gitHubApi, UserMapper userMapper, GitHubProperties properties) {
        this.gitHubApi = gitHubApi;
        this.userMapper = userMapper;
        this.reposPerPage = properties.reposPerPage();
        this.reposMaxPages = properties.reposMaxPages();
    }

    /**
     * Returns the merged profile + repositories for the given username. Results are
     * cached, so a repeated lookup within the TTL does not hit GitHub again.
     */
    @Cacheable(CacheConfig.USERS_CACHE)
    public UserResponse getUser(String username) {
        // Reached only on a cache miss (@Cacheable short-circuits hits), so this
        // effectively logs each miss and every outbound GitHub call.
        log.info("Fetching GitHub data for user '{}'", username);
        try {
            GitHubUser user = gitHubApi.getUser(username);
            List<GitHubRepo> repos = fetchAllRepos(username);
            return userMapper.toUserResponse(user, repos);
        } catch (RestClientResponseException ex) {
            throw translate(username, ex);
        } catch (ResourceAccessException ex) {
            throw new GitHubUnavailableException("Could not reach the GitHub API", ex);
        }
    }

    /**
     * Fetches every page of the user's public repositories, following GitHub's
     * {@code Link: rel="next"} pagination until there are no more pages, the returned
     * page is empty, or the configured page cap is reached (bounds worst-case work for
     * accounts with a very large number of repositories).
     */
    private List<GitHubRepo> fetchAllRepos(String username) {
        List<GitHubRepo> allRepos = new ArrayList<>();
        int pagesFetched = 0;
        for (int page = 1; page <= reposMaxPages; page++) {
            ResponseEntity<List<GitHubRepo>> response = gitHubApi.getRepos(username, reposPerPage, page);
            List<GitHubRepo> body = response.getBody();
            if (body == null || body.isEmpty()) {
                break;
            }
            allRepos.addAll(body);
            pagesFetched = page;
            if (!hasNextPage(response.getHeaders())) {
                break;
            }
            if (page == reposMaxPages) {
                log.warn("Hit repo page cap ({}) for user '{}'; results may be truncated", reposMaxPages, username);
            }
        }
        log.debug("Fetched {} repos across {} page(s) for user '{}'", allRepos.size(), pagesFetched, username);
        return allRepos;
    }

    /** True when GitHub's {@code Link} header advertises a {@code rel="next"} page. */
    static boolean hasNextPage(HttpHeaders headers) {
        List<String> linkHeaders = headers.get(HttpHeaders.LINK);
        if (linkHeaders == null) {
            return false;
        }
        return linkHeaders.stream().anyMatch(link -> link.contains("rel=\"next\""));
    }

    private RuntimeException translate(String username, RestClientResponseException ex) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == HttpStatus.NOT_FOUND) {
            return new UserNotFoundException(username);
        }
        if (status == HttpStatus.TOO_MANY_REQUESTS || isRateLimited(ex)) {
            return new GitHubRateLimitException(retryAfter(ex.getResponseHeaders()));
        }
        return new GitHubUnavailableException("GitHub API returned an unexpected status: " + ex.getStatusCode(), ex);
    }

    /** GitHub signals an exhausted rate limit with 403 and {@code X-RateLimit-Remaining: 0}. */
    private boolean isRateLimited(RestClientResponseException ex) {
        return ex.getStatusCode().value() == HttpStatus.FORBIDDEN.value()
                && "0".equals(ex.getResponseHeaders() == null ? null
                : ex.getResponseHeaders().getFirst("X-RateLimit-Remaining"));
    }

    /**
     * Derives how long the caller should wait, per GitHub's best-practices guidance:
     * prefer the {@code Retry-After} delta (seconds), otherwise fall back to
     * {@code X-RateLimit-Reset} (epoch seconds) minus now. Returns {@code null} when
     * GitHub gave no usable hint.
     */
    private Duration retryAfter(HttpHeaders headers) {
        if (headers == null) {
            return null;
        }
        String retryAfter = headers.getFirst("Retry-After");
        if (StringUtils.hasText(retryAfter)) {
            try {
                return Duration.ofSeconds(Long.parseLong(retryAfter.trim()));
            } catch (NumberFormatException ignored) {
                // Retry-After can also be an HTTP-date; GitHub uses seconds, so ignore other forms.
            }
        }
        String reset = headers.getFirst("X-RateLimit-Reset");
        if (StringUtils.hasText(reset)) {
            try {
                long secondsUntilReset = Long.parseLong(reset.trim()) - Instant.now().getEpochSecond();
                return Duration.ofSeconds(Math.max(0, secondsUntilReset));
            } catch (NumberFormatException ignored) {
                // Malformed header; treat as no hint.
            }
        }
        return null;
    }
}
