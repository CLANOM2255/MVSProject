package com.mvs.messenger.websocket;

import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who is currently online: userId to the set of that user's open sessions.
 *
 * A set rather than a single session, because one account legitimately has more
 * than one live connection: a second device, or the brief overlap during a
 * reconnect when the old socket has not timed out yet. Storing one session per
 * user would silently evict the earlier connection and messages would vanish
 * into a socket nobody is reading.
 *
 * ConcurrentHashMap with synchronized sets: connects and disconnects arrive on
 * different container threads, and a plain HashMap can corrupt itself or spin
 * during a concurrent resize.
 *
 * Known limitation: this registry lives in one process. Multiple server
 * instances would need a shared broker (Redis Pub/Sub, RabbitMQ) so that
 * participants landing on different nodes can still reach each other.
 */
@Component
public class SessionRegistry {

    private final Map<Long, Set<WebSocketSession>> sessions = new ConcurrentHashMap<>();

    public void register(Long userId, WebSocketSession session) {
        sessions.computeIfAbsent(userId,
                        id -> Collections.synchronizedSet(ConcurrentHashMap.newKeySet()))
                .add(session);
    }

    public void unregister(Long userId, WebSocketSession session) {
        Set<WebSocketSession> userSessions = sessions.get(userId);
        if (userSessions == null) {
            return;
        }
        userSessions.remove(session);
        if (userSessions.isEmpty()) {
            sessions.remove(userId);
        }
    }

    /** All live sessions of a user. Empty when the user is offline. */
    public Set<WebSocketSession> find(Long userId) {
        Set<WebSocketSession> userSessions = sessions.get(userId);
        if (userSessions == null) {
            return Set.of();
        }
        userSessions.removeIf(s -> !s.isOpen());
        return Set.copyOf(userSessions);
    }

    public boolean isOnline(Long userId) {
        return !find(userId).isEmpty();
    }

    public int onlineCount() {
        return sessions.size();
    }
}
