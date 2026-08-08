package com.mvs.messenger.service;

import com.mvs.messenger.dto.MessageDto;
import com.mvs.messenger.dto.UnreadCount;
import com.mvs.messenger.model.Message;
import com.mvs.messenger.model.MessageType;
import com.mvs.messenger.repository.MessageRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class MessageService {

    private final MessageRepository repository;

    public MessageService(MessageRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public MessageDto save(Long senderId, Long recipientId, String ciphertext, String iv, MessageType type) {
        Message saved = repository.save(new Message(senderId, recipientId, ciphertext, iv, type));
        return MessageDto.from(saved);
    }

    @Transactional(readOnly = true)
    public List<MessageDto> conversation(Long userA, Long userB) {
        return repository.findConversation(userA, userB).stream()
                .map(MessageDto::from)
                .toList();
    }

    /** Messages that piled up while the recipient was offline. */
    @Transactional
    public List<MessageDto> drainUndelivered(Long recipientId) {
        List<Message> pending = repository.findByRecipientIdAndDeliveredFalseOrderBySentAtAsc(recipientId);
        pending.forEach(m -> m.setDelivered(true));
        repository.saveAll(pending);
        return pending.stream().map(MessageDto::from).toList();
    }

    /** Unread totals per sender, used to render badges in the contact list. */
    @Transactional(readOnly = true)
    public List<UnreadCount> unreadCounts(Long userId) {
        return repository.countUnreadBySender(userId).stream()
                .map(row -> new UnreadCount(
                        ((Number) row[0]).longValue(),
                        ((Number) row[1]).longValue()))
                .toList();
    }

    /** Called when the recipient opens a conversation. */
    @Transactional
    public int markConversationRead(Long userId, Long peerId) {
        return repository.markConversationRead(userId, peerId);
    }

    @Transactional
    public void markDelivered(Long messageId) {
        repository.findById(messageId).ifPresent(m -> {
            m.setDelivered(true);
            repository.save(m);
        });
    }
}
