package com.pinkerton.githubuserservice.service.exception;

/** Raised when GitHub has no user with the requested username (upstream 404). */
public class UserNotFoundException extends RuntimeException {

    public UserNotFoundException(String username) {
        super("No GitHub user found with username '" + username + "'");
    }
}
