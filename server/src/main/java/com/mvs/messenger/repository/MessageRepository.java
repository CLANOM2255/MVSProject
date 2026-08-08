package com.mvs.messenger.repository;

import com.mvs.messenger.model.Message;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface MessageRepository extends JpaRepository<Message, Long> {

    /** Full conversation between two users, oldest first. */
    @Query("SELECT m FROM Message m WHERE " +
           "(m.senderId = :a AND m.recipientId = :b) OR " +
           "(m.senderId = :b AND m.recipientId = :a) " +
           "ORDER BY m.sentAt ASC")
    List<Message> findConversation(@Param("a") Long a, @Param("b") Long b);

    /** Queued messages, handed over as soon as the recipient reconnects. */
    List<Message> findByRecipientIdAndDeliveredFalseOrderBySentAtAsc(Long recipientId);

    /**
     * Unread totals grouped by sender.
     *
     * Aggregating in SQL rather than loading rows and counting in Java: the
     * database does this in one indexed pass, and the payload is a handful of
     * pairs instead of every unread message body.
     */
    @Query("SELECT m.senderId, COUNT(m) FROM Message m " +
           "WHERE m.recipientId = :userId AND m.readByRecipient = false " +
           "GROUP BY m.senderId")
    List<Object[]> countUnreadBySender(@Param("userId") Long userId);

    @Modifying
    @Query("UPDATE Message m SET m.readByRecipient = true " +
           "WHERE m.recipientId = :userId AND m.senderId = :peerId AND m.readByRecipient = false")
    int markConversationRead(@Param("userId") Long userId, @Param("peerId") Long peerId);
}
