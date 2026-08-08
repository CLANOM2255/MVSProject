package com.mvs.messenger.websocket;

import com.mvs.messenger.security.JwtService;
import io.jsonwebtoken.Claims;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.util.Map;

/**
 * Authenticates during the HTTP handshake, before the protocol upgrade.
 *
 * Rejecting here returns an HTTP error and the socket is never opened, so an
 * unauthenticated client cannot occupy server resources at all. Validating after
 * the upgrade would let it linger until the first frame arrives.
 *
 * The token is read from the Authorization header — OkHttp can set headers on the
 * handshake request, so the browser WebSocket API's limitation does not apply here.
 * A ?token= query parameter is accepted as a fallback for manual debugging only:
 * URLs end up in proxy and server logs, headers do not.
 */
@Component
public class JwtHandshakeInterceptor implements HandshakeInterceptor {

    public static final String ATTR_USER_ID = "userId";
    public static final String ATTR_USERNAME = "username";

    private final JwtService jwtService;

    public JwtHandshakeInterceptor(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request,
                                   ServerHttpResponse response,
                                   WebSocketHandler wsHandler,
                                   Map<String, Object> attributes) {

        String token = extractToken(request);
        if (token == null) {
            return false;
        }

        Claims claims = jwtService.parse(token);
        if (claims == null) {
            return false;
        }

        attributes.put(ATTR_USER_ID, claims.get("userId", Number.class).longValue());
        attributes.put(ATTR_USERNAME, claims.getSubject());
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request,
                               ServerHttpResponse response,
                               WebSocketHandler wsHandler,
                               Exception exception) {
        // nothing to do
    }

    private String extractToken(ServerHttpRequest request) {
        String header = request.getHeaders().getFirst("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            return header.substring(7);
        }

        String query = request.getURI().getQuery();
        if (query != null) {
            for (String pair : query.split("&")) {
                if (pair.startsWith("token=")) {
                    return pair.substring("token=".length());
                }
            }
        }
        return null;
    }
}
