package com.pinkerton.githubuserservice.service;

import com.pinkerton.githubuserservice.api.dto.RepoResponse;
import com.pinkerton.githubuserservice.api.dto.UserResponse;
import com.pinkerton.githubuserservice.client.dto.GitHubRepo;
import com.pinkerton.githubuserservice.client.dto.GitHubUser;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Translates GitHub's API models into the customer-facing {@link UserResponse}.
 */
@Component
public class UserMapper {

    /** GitHub returns ISO-8601 (e.g. "2011-01-25T18:44:36Z"); convert it to RFC-1123 in GMT. */
    private static final DateTimeFormatter RFC_1123_GMT = DateTimeFormatter.RFC_1123_DATE_TIME
            .withZone(ZoneOffset.UTC)
            .withLocale(Locale.US);

    public UserResponse toUserResponse(GitHubUser user, List<GitHubRepo> repos) {
        return new UserResponse(
                user.login(),
                user.name(),
                user.avatarUrl(),
                user.location(),
                user.email(),
                user.url(),
                formatCreatedAt(user.createdAt()),
                toRepoResponses(repos));
    }

    private List<RepoResponse> toRepoResponses(List<GitHubRepo> repos) {
        if (repos == null) {
            return List.of();
        }
        return repos.stream()
                .map(repo -> new RepoResponse(repo.name(), repo.url()))
                .toList();
    }

    private String formatCreatedAt(Instant createdAt) {
        return createdAt == null ? null : RFC_1123_GMT.format(createdAt);
    }
}
