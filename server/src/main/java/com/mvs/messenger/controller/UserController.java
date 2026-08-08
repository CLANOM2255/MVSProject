package com.mvs.messenger.controller;

import com.mvs.messenger.dto.PublicKeyRequest;
import com.mvs.messenger.dto.UserDto;
import com.mvs.messenger.model.User;
import com.mvs.messenger.repository.UserRepository;
import com.mvs.messenger.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserRepository userRepository;

    public UserController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /** Contact list: everyone except the caller. */
    @GetMapping
    public List<UserDto> listContacts(@AuthenticationPrincipal AuthenticatedUser me) {
        return userRepository.findByIdNot(me.getId())
                .stream()
                .map(UserDto::from)
                .toList();
    }

    @GetMapping("/me")
    public UserDto me(@AuthenticationPrincipal AuthenticatedUser me) {
        return UserDto.from(findOrThrow(me.getId()));
    }

    /**
     * A peer's public key. The client fetches it once, derives the shared secret
     * via ECDH and encrypts locally from then on.
     */
    @GetMapping("/{id}/public-key")
    public UserDto publicKey(@PathVariable Long id) {
        return UserDto.from(findOrThrow(id));
    }

    /** Publish or rotate the caller's own public key, e.g. after a reinstall. */
    @PostMapping("/me/public-key")
    public ResponseEntity<UserDto> uploadPublicKey(@AuthenticationPrincipal AuthenticatedUser me,
                                                   @Valid @RequestBody PublicKeyRequest request) {
        User user = findOrThrow(me.getId());
        user.setPublicKey(request.publicKey());
        return ResponseEntity.ok(UserDto.from(userRepository.save(user)));
    }

    private User findOrThrow(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }
}
