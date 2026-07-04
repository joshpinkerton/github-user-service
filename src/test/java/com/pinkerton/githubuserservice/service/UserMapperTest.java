package com.pinkerton.githubuserservice.service;

import com.pinkerton.githubuserservice.api.dto.UserResponse;
import com.pinkerton.githubuserservice.client.dto.GitHubRepo;
import com.pinkerton.githubuserservice.client.dto.GitHubUser;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class UserMapperTest {

    private final UserMapper mapper = new UserMapper();

    @Test
    void mapsFieldsAndReformatsDateToRfc1123() {
        GitHubUser user = new GitHubUser(
                "octocat",
                "The Octocat",
                "https://avatars.githubusercontent.com/u/583231?v=4",
                "San Francisco",
                null,
                "https://api.github.com/users/octocat",
                Instant.parse("2011-01-25T18:44:36Z"));
        List<GitHubRepo> repos = List.of(
                new GitHubRepo("boysenberry-repo-1", "https://api.github.com/repos/octocat/boysenberry-repo-1"));

        UserResponse response = mapper.toUserResponse(user, repos);

        assertThat(response.userName()).isEqualTo("octocat");
        assertThat(response.displayName()).isEqualTo("The Octocat");
        assertThat(response.avatar()).isEqualTo("https://avatars.githubusercontent.com/u/583231?v=4");
        assertThat(response.geoLocation()).isEqualTo("San Francisco");
        assertThat(response.email()).isNull();
        assertThat(response.url()).isEqualTo("https://api.github.com/users/octocat");
        // The exact format required by the contract.
        assertThat(response.createdAt()).isEqualTo("Tue, 25 Jan 2011 18:44:36 GMT");
        assertThat(response.repos()).singleElement().satisfies(repo -> {
            assertThat(repo.name()).isEqualTo("boysenberry-repo-1");
            assertThat(repo.url()).isEqualTo("https://api.github.com/repos/octocat/boysenberry-repo-1");
        });
    }

    @Test
    void toleratesNullOptionalFieldsAndNullRepos() {
        GitHubUser user = new GitHubUser("ghost", null, null, null, null, null, null);

        UserResponse response = mapper.toUserResponse(user, null);

        assertThat(response.userName()).isEqualTo("ghost");
        assertThat(response.displayName()).isNull();
        assertThat(response.createdAt()).isNull();
        assertThat(response.repos()).isEmpty();
    }
}
