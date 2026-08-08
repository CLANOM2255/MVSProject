package com.mvs.messenger.data.model;

public class UserDto {

    private Long id;
    private String username;
    private String displayName;
    private String publicKey;

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getDisplayName() { return displayName; }
    public String getPublicKey() { return publicKey; }

    public boolean hasPublicKey() {
        return publicKey != null && !publicKey.isEmpty();
    }
}
