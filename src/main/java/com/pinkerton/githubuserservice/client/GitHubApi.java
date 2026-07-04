package com.pinkerton.githubuserservice.client;

import com.pinkerton.githubuserservice.client.dto.GitHubRepo;
import com.pinkerton.githubuserservice.client.dto.GitHubUser;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

import java.util.List;

/**
 * Declarative HTTP client for the GitHub REST API. The concrete implementation is
 * generated at runtime from these annotations (see {@link GitHubClientConfig}), which
 * keeps the transport details out of the service layer and makes the client trivial to
 * stub in tests.
 */
@HttpExchange(url = "/users", accept = "application/vnd.github+json")
public interface GitHubApi {

    /** Fetches a single user's profile. Throws on a non-2xx response (e.g. 404). */
    @GetExchange("/{username}")
    GitHubUser getUser(@PathVariable String username);

    /**
     * Fetches one page of the user's public repositories. The full {@link ResponseEntity}
     * is returned so the caller can read the {@code Link} header to detect further pages.
     */
    @GetExchange("/{username}/repos")
    ResponseEntity<List<GitHubRepo>> getRepos(
            @PathVariable String username,
            @RequestParam("per_page") int perPage,
            @RequestParam("page") int page);
}
