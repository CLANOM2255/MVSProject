package com.mvs.messenger.dto;

import com.mvs.messenger.model.Message;
import com.mvs.messenger.model.MessageType;

/**
 * Wire format for a message.
 *
 * sentAt is epoch milliseconds rather than Instant: Gson on the client cannot
 * serialize Instant without a custom adapter, and adding one is not worth
 * a dependency for a single field.
 */
public record MessageDto(
        Long id,
        Long senderId,
        Long recipientId,
        String ciphertext,
        String iv,
        MessageType type,
        long sentAt
) {
    public static MessageDto from(Message m) {
        return new MessageDto(
                m.getId(),
                m.getSenderId(),
                m.getRecipientId(),
                m.getCiphertext(),
                m.getIv(),
                m.getType(),
                m.getSentAt().toEpochMilli()
        );
    }
}
