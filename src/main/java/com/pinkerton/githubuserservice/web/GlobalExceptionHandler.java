package com.pinkerton.githubuserservice.web;

import com.pinkerton.githubuserservice.service.exception.GitHubRateLimitException;
import com.pinkerton.githubuserservice.service.exception.GitHubUnavailableException;
import com.pinkerton.githubuserservice.service.exception.UserNotFoundException;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

import java.time.Duration;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(UserNotFoundException.class)
    ProblemDetail handleUserNotFound(UserNotFoundException ex) {
        log.debug("User not found: {}", ex.getMessage());
        return problem(HttpStatus.NOT_FOUND, "User not found", ex.getMessage());
    }

    @ExceptionHandler({HandlerMethodValidationException.class, ConstraintViolationException.class})
    ProblemDetail handleValidation(Exception ex) {
        log.debug("Rejected invalid request: {}", ex.getMessage());
        return problem(HttpStatus.BAD_REQUEST, "Invalid request",
                "The provided username is not a valid GitHub username.");
    }

    @ExceptionHandler(GitHubRateLimitException.class)
    ResponseEntity<ProblemDetail> handleRateLimit(GitHubRateLimitException ex) {
        ProblemDetail body = problem(HttpStatus.TOO_MANY_REQUESTS, "Rate limited", ex.getMessage());
        ResponseEntity.BodyBuilder response = ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS);
        // Surface GitHub's wait hint so callers can back off politely (RFC 9110 Retry-After).
        Duration retryAfter = ex.retryAfter();
        log.warn("GitHub rate limit exhausted (retryAfter={})", retryAfter);
        if (retryAfter != null) {
            response.header(HttpHeaders.RETRY_AFTER, Long.toString(retryAfter.toSeconds()));
        }
        return response.body(body);
    }

    @ExceptionHandler(GitHubUnavailableException.class)
    ProblemDetail handleUnavailable(GitHubUnavailableException ex) {
        // Log the underlying cause for diagnostics; don't leak internals to the client.
        log.warn("GitHub API unavailable: {}", ex.getMessage(), ex);
        return problem(HttpStatus.BAD_GATEWAY, "Upstream unavailable",
                "The GitHub API is currently unavailable. Please try again later.");
    }

    private ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, detail);
        problemDetail.setTitle(title);
        return problemDetail;
    }
}
