package com.pinkerton.githubuserservice.service;

import com.pinkerton.githubuserservice.api.dto.UserResponse;
import com.pinkerton.githubuserservice.client.GitHubApi;
import com.pinkerton.githubuserservice.client.dto.GitHubRepo;
import com.pinkerton.githubuserservice.client.dto.GitHubUser;
import com.pinkerton.githubuserservice.config.GitHubProperties;
import com.pinkerton.githubuserservice.service.exception.GitHubRateLimitException;
import com.pinkerton.githubuserservice.service.exception.GitHubUnavailableException;
import com.pinkerton.githubuserservice.service.exception.UserNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GitHubUserServiceTest {

    private static final GitHubProperties PROPERTIES = new GitHubProperties(
            "https://api.github.com", null, Duration.ofSeconds(3), Duration.ofSeconds(5), 100, 10,
            new GitHubProperties.Cache(Duration.ofMinutes(10), 1000));

    private static final HttpHeaders NEXT_PAGE = nextPageHeaders();

    private static HttpHeaders nextPageHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.LINK,
                "<https://api.github.com/user/1/repos?page=2>; rel=\"next\", "
                        + "<https://api.github.com/user/1/repos?page=2>; rel=\"last\"");
        return headers;
    }

    @Mock
    private GitHubApi gitHubApi;

    private GitHubUserService service() {
        return new GitHubUserService(gitHubApi, new UserMapper(), PROPERTIES);
    }

    @Test
    void mergesProfileAndRepos() {
        when(gitHubApi.getUser("octocat")).thenReturn(new GitHubUser(
                "octocat", "The Octocat", "avatar", "San Francisco", null,
                "https://api.github.com/users/octocat", Instant.parse("2011-01-25T18:44:36Z")));
        when(gitHubApi.getRepos("octocat", 100, 1)).thenReturn(ResponseEntity.ok(List.of(
                new GitHubRepo("boysenberry-repo-1", "https://api.github.com/repos/octocat/boysenberry-repo-1"))));

        UserResponse response = service().getUser("octocat");

        assertThat(response.userName()).isEqualTo("octocat");
        assertThat(response.createdAt()).isEqualTo("Tue, 25 Jan 2011 18:44:36 GMT");
        assertThat(response.repos()).hasSize(1);
    }

    @Test
    void followsPaginationUntilNoNextLink() {
        when(gitHubApi.getUser("octocat")).thenReturn(new GitHubUser(
                "octocat", "The Octocat", "avatar", "San Francisco", null,
                "https://api.github.com/users/octocat", Instant.parse("2011-01-25T18:44:36Z")));
        // Page 1 advertises a next page via the Link header; page 2 does not, ending the loop.
        when(gitHubApi.getRepos("octocat", 100, 1)).thenReturn(new ResponseEntity<>(
                List.of(new GitHubRepo("repo-1", "url-1")), NEXT_PAGE, HttpStatus.OK));
        when(gitHubApi.getRepos("octocat", 100, 2)).thenReturn(ResponseEntity.ok(
                List.of(new GitHubRepo("repo-2", "url-2"))));

        UserResponse response = service().getUser("octocat");

        assertThat(response.repos()).extracting("name").containsExactly("repo-1", "repo-2");
    }

    @Test
    void translatesForbiddenAndCapturesRetryAfter() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-RateLimit-Remaining", "0");
        headers.set("Retry-After", "30");
        when(gitHubApi.getUser("octocat"))
                .thenThrow(HttpClientErrorException.create(HttpStatus.FORBIDDEN, "Forbidden",
                        headers, new byte[0], null));

        GitHubRateLimitException ex = catchThrowableOfType(
                GitHubRateLimitException.class, () -> service().getUser("octocat"));

        assertThat(ex.retryAfter()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void translatesNotFound() {
        when(gitHubApi.getUser("ghost"))
                .thenThrow(HttpClientErrorException.create(HttpStatus.NOT_FOUND, "Not Found",
                        HttpHeaders.EMPTY, new byte[0], null));

        assertThatThrownBy(() -> service().getUser("ghost"))
                .isInstanceOf(UserNotFoundException.class);
    }

    @Test
    void translatesTooManyRequests() {
        when(gitHubApi.getUser("octocat"))
                .thenThrow(HttpClientErrorException.create(HttpStatus.TOO_MANY_REQUESTS, "Too Many Requests",
                        HttpHeaders.EMPTY, new byte[0], null));

        assertThatThrownBy(() -> service().getUser("octocat"))
                .isInstanceOf(GitHubRateLimitException.class);
    }

    @Test
    void translatesForbiddenWithExhaustedRateLimit() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-RateLimit-Remaining", "0");
        when(gitHubApi.getUser("octocat"))
                .thenThrow(HttpClientErrorException.create(HttpStatus.FORBIDDEN, "Forbidden",
                        headers, new byte[0], null));

        assertThatThrownBy(() -> service().getUser("octocat"))
                .isInstanceOf(GitHubRateLimitException.class);
    }

    @Test
    void translatesServerErrorToUnavailable() {
        when(gitHubApi.getUser("octocat"))
                .thenThrow(HttpServerErrorException.create(HttpStatus.INTERNAL_SERVER_ERROR, "Server Error",
                        HttpHeaders.EMPTY, new byte[0], null));

        assertThatThrownBy(() -> service().getUser("octocat"))
                .isInstanceOf(GitHubUnavailableException.class);
    }

    @Test
    void translatesTimeoutToUnavailable() {
        when(gitHubApi.getUser("octocat"))
                .thenThrow(new ResourceAccessException("Read timed out"));

        assertThatThrownBy(() -> service().getUser("octocat"))
                .isInstanceOf(GitHubUnavailableException.class);
    }
}
