package com.pinkerton.githubuserservice.client;

import com.pinkerton.githubuserservice.config.GitHubProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

import java.net.http.HttpClient;

/**
 * Wires the {@link GitHubApi} declarative client onto a {@link RestClient} backed by
 * the application's configuration: base URL, connect/read timeouts (so a slow GitHub
 * can never hang a request thread), and an optional bearer token that is only attached
 * when configured.
 */
@Slf4j
@Configuration
public class GitHubClientConfig {

    @Bean
    GitHubApi gitHubApi(GitHubProperties properties) {
        boolean authenticated = StringUtils.hasText(properties.token());
        log.info("GitHub client configured (baseUrl={}, authenticated={})", properties.baseUrl(), authenticated);

        RestClient.Builder restClientBuilder = RestClient.builder()
                .baseUrl(properties.baseUrl())
                .requestFactory(requestFactory(properties));

        if (authenticated) {
            restClientBuilder.requestInterceptor((request, body, execution) -> {
                request.getHeaders().set(HttpHeaders.AUTHORIZATION, "Bearer " + properties.token());
                return execution.execute(request, body);
            });
        }

        HttpServiceProxyFactory factory = HttpServiceProxyFactory
                .builderFor(RestClientAdapter.create(restClientBuilder.build()))
                .build();
        return factory.createClient(GitHubApi.class);
    }

    /** Applies connect and read timeouts using the JDK HTTP client. */
    private JdkClientHttpRequestFactory requestFactory(GitHubProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());
        return requestFactory;
    }
}
