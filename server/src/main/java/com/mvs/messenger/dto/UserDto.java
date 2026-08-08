package com.mvs.messenger.dto;

import com.mvs.messenger.model.User;

public record UserDto(Long id, String username, String displayName, String publicKey) {

    public static UserDto from(User user) {
        return new UserDto(user.getId(), user.getUsername(), user.getDisplayName(), user.getPublicKey());
    }
}
