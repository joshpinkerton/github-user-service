package com.pinkerton.githubuserservice.web;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.pinkerton.githubuserservice.support.Fixtures;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full-slice test: the real controller, service, mapper, cache, and declarative HTTP
 * client run against a WireMock stand-in for GitHub. This exercises real HTTP,
 * JSON (de)serialization, the contract's field names, error mapping, and caching.
 */
@SpringBootTest
@AutoConfigureMockMvc
class UserControllerIntegrationTest {

    private static final WireMockServer GITHUB = new WireMockServer(options().dynamicPort());

    static {
        GITHUB.start();
    }

    @AfterAll
    static void stopGitHub() {
        GITHUB.stop();
    }

    @DynamicPropertySource
    static void gitHubProperties(DynamicPropertyRegistry registry) {
        registry.add("github.base-url", GITHUB::baseUrl);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CacheManager cacheManager;

    @BeforeEach
    void reset() {
        GITHUB.resetAll();
        cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).clear());
    }

    @Test
    void returnsMergedUserInContractShape() throws Exception {
        stubUser();
        stubRepos();

        mockMvc.perform(get("/api/v1/users/octocat"))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.user_name").value("octocat"))
                .andExpect(jsonPath("$.display_name").value("The Octocat"))
                .andExpect(jsonPath("$.avatar").value("https://avatars.githubusercontent.com/u/583231?v=4"))
                .andExpect(jsonPath("$.geo_location").value("San Francisco"))
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.url").value("https://api.github.com/users/octocat"))
                .andExpect(jsonPath("$.created_at").value("Tue, 25 Jan 2011 18:44:36 GMT"))
                .andExpect(jsonPath("$.repos[0].name").value("boysenberry-repo-1"))
                .andExpect(jsonPath("$.repos[0].url")
                        .value("https://api.github.com/repos/octocat/boysenberry-repo-1"));
    }

    @Test
    void cachesSoSecondCallDoesNotHitGitHub() throws Exception {
        stubUser();
        stubRepos();

        mockMvc.perform(get("/api/v1/users/octocat")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users/octocat")).andExpect(status().isOk());

        GITHUB.verify(1, getRequestedFor(urlEqualTo("/users/octocat")));
    }

    @Test
    void echoesClientSuppliedRequestId() throws Exception {
        stubUser();
        stubRepos();

        mockMvc.perform(get("/api/v1/users/octocat").header("X-Request-Id", "demo-123"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "demo-123"));
    }

    @Test
    void returnsNotFoundForUnknownUser() throws Exception {
        GITHUB.stubFor(WireMock.get(urlEqualTo("/users/ghost")).willReturn(aResponse().withStatus(404)));

        mockMvc.perform(get("/api/v1/users/ghost"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("User not found"));
    }

    @Test
    void returnsBadRequestForInvalidUsername() throws Exception {
        mockMvc.perform(get("/api/v1/users/bad!name"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid request"));
    }

    @Test
    void followsPaginationAcrossPages() throws Exception {
        stubUser();
        // Page 1 points to a next page via the Link header; page 2 ends the sequence.
        GITHUB.stubFor(WireMock.get(urlPathEqualTo("/users/octocat/repos"))
                .withQueryParam("page", equalTo("1"))
                .willReturn(okJson("[{\"name\":\"repo-1\",\"url\":\"url-1\"}]")
                        .withHeader("Link", "<" + GITHUB.baseUrl()
                                + "/users/octocat/repos?page=2>; rel=\"next\"")));
        GITHUB.stubFor(WireMock.get(urlPathEqualTo("/users/octocat/repos"))
                .withQueryParam("page", equalTo("2"))
                .willReturn(okJson("[{\"name\":\"repo-2\",\"url\":\"url-2\"}]")));

        mockMvc.perform(get("/api/v1/users/octocat"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.repos[0].name").value("repo-1"))
                .andExpect(jsonPath("$.repos[1].name").value("repo-2"))
                .andExpect(jsonPath("$.repos.length()").value(2));
    }

    @Test
    void returnsTooManyRequestsWithRetryAfterWhenRateLimited() throws Exception {
        GITHUB.stubFor(WireMock.get(urlEqualTo("/users/octocat")).willReturn(aResponse()
                .withStatus(403)
                .withHeader("X-RateLimit-Remaining", "0")
                .withHeader("Retry-After", "60")));

        mockMvc.perform(get("/api/v1/users/octocat"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"))
                .andExpect(jsonPath("$.title").value("Rate limited"));
    }

    private void stubUser() {
        GITHUB.stubFor(WireMock.get(urlEqualTo("/users/octocat"))
                .willReturn(okJson(Fixtures.read("fixtures/octocat-user.json"))));
    }

    private void stubRepos() {
        GITHUB.stubFor(WireMock.get(urlPathEqualTo("/users/octocat/repos"))
                .willReturn(okJson(Fixtures.read("fixtures/octocat-repos.json"))));
    }
}
