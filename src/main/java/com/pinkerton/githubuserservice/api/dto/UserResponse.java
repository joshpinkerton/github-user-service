package com.pinkerton.githubuserservice.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * The merged, client-facing payload returned by {@code GET /api/v1/users/{username}}.
 *
 * @param userName    GitHub {@code login}
 * @param displayName GitHub {@code name}
 * @param avatar      GitHub {@code avatar_url}
 * @param geoLocation GitHub {@code location}
 * @param email       GitHub {@code email} (nullable)
 * @param url         GitHub API {@code url}
 * @param createdAt   account creation time formatted as RFC-1123 (e.g. "Tue, 25 Jan 2011 18:44:36 GMT")
 * @param repos       the user's public repositories (name + API url)
 */
public record UserResponse(
        @JsonProperty("user_name") String userName,
        @JsonProperty("display_name") String displayName,
        @JsonProperty("avatar") String avatar,
        @JsonProperty("geo_location") String geoLocation,
        @JsonProperty("email") String email,
        @JsonProperty("url") String url,
        @JsonProperty("created_at") String createdAt,
        @JsonProperty("repos") List<RepoResponse> repos) {
}
