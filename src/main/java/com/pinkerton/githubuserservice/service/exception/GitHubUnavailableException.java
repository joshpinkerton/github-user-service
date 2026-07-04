package com.pinkerton.githubuserservice.service.exception;

public class GitHubUnavailableException extends RuntimeException {

    public GitHubUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
