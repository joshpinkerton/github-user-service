package com.pinkerton.githubuserservice.support;

import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/** Small helper to load JSON fixtures from the test classpath. */
public final class Fixtures {

    private Fixtures() {
    }

    public static String read(String path) {
        try {
            return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read fixture: " + path, e);
        }
    }
}
