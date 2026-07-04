package com.pinkerton.githubuserservice.service.exception;

import java.time.Duration;

/** Raised when GitHub rejects a request because the rate limit has been exhausted. */
public class GitHubRateLimitException extends RuntimeException {

    private final transient Duration retryAfter;

    public GitHubRateLimitException() {
        this(null);
    }

    /**
     * @param retryAfter how long the caller should wait before retrying, derived from
     *                   GitHub's {@code Retry-After} / {@code X-RateLimit-Reset} headers;
     *                   {@code null} when GitHub gave no hint.
     */
    public GitHubRateLimitException(Duration retryAfter) {
        super("GitHub API rate limit exceeded. Try again later or configure a token.");
        this.retryAfter = retryAfter;
    }

    /** The suggested wait before retrying, or {@code null} if GitHub gave no hint. */
    public Duration retryAfter() {
        return retryAfter;
    }
}
