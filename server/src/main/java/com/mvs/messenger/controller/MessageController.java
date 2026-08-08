package com.mvs.messenger.controller;

import com.mvs.messenger.dto.MessageDto;
import com.mvs.messenger.dto.UnreadCount;
import com.mvs.messenger.security.AuthenticatedUser;
import com.mvs.messenger.service.MessageService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/messages")
public class MessageController {

    private final MessageService messageService;

    public MessageController(MessageService messageService) {
        this.messageService = messageService;
    }

    /** Conversation history with one peer. Loaded once when the chat opens. */
    @GetMapping("/{peerId}")
    public List<MessageDto> conversation(@AuthenticationPrincipal AuthenticatedUser me,
                                         @PathVariable Long peerId) {
        return messageService.conversation(me.getId(), peerId);
    }

    /** Unread totals per sender for the contact list badges. */
    @GetMapping("/unread")
    public List<UnreadCount> unread(@AuthenticationPrincipal AuthenticatedUser me) {
        return messageService.unreadCounts(me.getId());
    }

    /** Marks everything from this peer as read. Called when the chat opens. */
    @PostMapping("/{peerId}/read")
    public ResponseEntity<Void> markRead(@AuthenticationPrincipal AuthenticatedUser me,
                                         @PathVariable Long peerId) {
        messageService.markConversationRead(me.getId(), peerId);
        return ResponseEntity.noContent().build();
    }
}
