package com.mvs.messenger.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mvs.messenger.dto.MessageDto;
import com.mvs.messenger.dto.OutgoingMessage;
import com.mvs.messenger.model.MessageType;
import com.mvs.messenger.service.MessageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.List;
import java.util.Set;

/**
 * The routing core of the messenger.
 *
 * This class receives an opaque string, persists it and forwards it. It never
 * inspects the payload, which is precisely why adding end-to-end encryption
 * required no changes here: from day one it only ever handled ciphertext.
 */
@Component
public class ChatWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(ChatWebSocketHandler.class);

    private final SessionRegistry registry;
    private final MessageService messageService;
    private final ObjectMapper mapper = new ObjectMapper();

    public ChatWebSocketHandler(SessionRegistry registry, MessageService messageService) {
        this.registry = registry;
        this.messageService = messageService;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        Long userId = userId(session);
        registry.register(userId, session);
        log.info("WS connected: userId={}, users online={}", userId, registry.onlineCount());

        List<MessageDto> pending = messageService.drainUndelivered(userId);
        for (MessageDto dto : pending) {
            send(session, dto);
        }
        if (!pending.isEmpty()) {
            log.info("Flushed {} queued messages to userId={}", pending.size(), userId);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        Long senderId = userId(session);

        OutgoingMessage incoming = mapper.readValue(message.getPayload(), OutgoingMessage.class);

        if (incoming.getRecipientId() == null || incoming.getCiphertext() == null) {
            log.warn("Malformed frame from userId={}, ignoring", senderId);
            return;
        }

        MessageDto saved = messageService.save(
                senderId,
                incoming.getRecipientId(),
                incoming.getCiphertext(),
                incoming.getIv() == null ? "" : incoming.getIv(),
                incoming.getType() == null ? MessageType.TEXT : incoming.getType()
        );

        // Echo to every session of the sender, so a second device of the same
        // account also shows the message it did not itself send
        broadcast(senderId, saved);

        Set<WebSocketSession> recipientSessions = registry.find(incoming.getRecipientId());
        if (recipientSessions.isEmpty()) {
            log.info("Recipient {} offline, message queued", incoming.getRecipientId());
        } else {
            broadcast(incoming.getRecipientId(), saved);
            messageService.markDelivered(saved.id());
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Long userId = userId(session);
        registry.unregister(userId, session);
        log.info("WS disconnected: userId={}, status={}, users online={}",
                userId, status, registry.onlineCount());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.error("WebSocket transport error", exception);
    }

    private void broadcast(Long userId, MessageDto dto) {
        for (WebSocketSession session : registry.find(userId)) {
            send(session, dto);
        }
    }

    private void send(WebSocketSession session, MessageDto dto) {
        try {
            // WebSocketSession is not thread-safe for concurrent writes
            synchronized (session) {
                if (session.isOpen()) {
                    session.sendMessage(new TextMessage(mapper.writeValueAsString(dto)));
                }
            }
        } catch (IOException e) {
            log.error("Failed to write to session", e);
        }
    }

    private Long userId(WebSocketSession session) {
        return (Long) session.getAttributes().get(JwtHandshakeInterceptor.ATTR_USER_ID);
    }
}
