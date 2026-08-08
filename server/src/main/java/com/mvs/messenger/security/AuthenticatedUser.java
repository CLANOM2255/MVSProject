package com.mvs.messenger.security;

import java.security.Principal;

/**
 * The caller behind the current request, injected into controllers
 * via @AuthenticationPrincipal.
 *
 * Implements Principal so the same object can identify a WebSocket session.
 */
public class AuthenticatedUser implements Principal {

    private final Long id;
    private final String username;

    public AuthenticatedUser(Long id, String username) {
        this.id = id;
        this.username = username;
    }

    public Long getId() { return id; }

    public String getUsername() { return username; }

    @Override
    public String getName() {
        return String.valueOf(id);
    }
}
