package com.pinkerton.githubuserservice.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record GitHubUser(
        String login,
        String name,
        @JsonProperty("avatar_url") String avatarUrl,
        String location,
        String email,
        String url,
        @JsonProperty("created_at") Instant createdAt) {
}
