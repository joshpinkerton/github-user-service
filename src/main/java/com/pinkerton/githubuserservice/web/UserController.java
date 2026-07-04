package com.pinkerton.githubuserservice.web;

import com.pinkerton.githubuserservice.api.dto.UserResponse;
import com.pinkerton.githubuserservice.service.GitHubUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.constraints.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    /**
     * GitHub usernames are alphanumeric with single hyphens (not leading/trailing),
     * up to 39 characters. Validating up front rejects bad input with a 400 before any
     * outbound call is made.
     */
    private static final String USERNAME_PATTERN = "^[A-Za-z0-9](?:[A-Za-z0-9]|-(?=[A-Za-z0-9])){0,38}$";

    private final GitHubUserService gitHubUserService;

    public UserController(GitHubUserService gitHubUserService) {
        this.gitHubUserService = gitHubUserService;
    }

    @Operation(summary = "Get merged GitHub profile and repositories for a username")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Merged user data"),
            @ApiResponse(responseCode = "400", description = "Invalid username"),
            @ApiResponse(responseCode = "404", description = "User not found"),
            @ApiResponse(responseCode = "429", description = "GitHub rate limit exceeded"),
            @ApiResponse(responseCode = "502", description = "GitHub API unavailable")
    })
    @GetMapping("/{username}")
    public UserResponse getUser(
            @PathVariable @Pattern(regexp = USERNAME_PATTERN, message = "invalid GitHub username") String username) {
        log.debug("GET user '{}'", username);
        return gitHubUserService.getUser(username);
    }
}
