package com.mvs.messenger.model;

import jakarta.persistence.*;
import java.time.Instant;

/**
 * A message as the server sees it.
 *
 * Note what is missing: there is no plaintext column. The server only ever holds
 * the AES-256-GCM ciphertext and its initialization vector. Decryption requires
 * a key derived on the participants' devices, which the server never receives.
 */
@Entity
@Table(name = "messages")
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long senderId;

    @Column(nullable = false)
    private Long recipientId;

    /** AES-256-GCM ciphertext, Base64 encoded. Unreadable without the session key. */
    @Lob
    @Column(nullable = false)
    private String ciphertext;

    /** 12-byte initialization vector, Base64 encoded. Unique per message. */
    @Column(nullable = false, length = 32)
    private String iv;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private MessageType type = MessageType.TEXT;

    @Column(nullable = false)
    private Instant sentAt = Instant.now();

    /** True once the message has been handed to a live socket. */
    @Column(nullable = false)
    private boolean delivered = false;

    /**
     * True once the recipient actually opened the conversation.
     *
     * Distinct from "delivered" on purpose: a message can reach the device and
     * still be unread. Unread counters and notifications key off this flag,
     * delivery retries key off the other one.
     */
    @Column(nullable = false)
    private boolean readByRecipient = false;

    protected Message() {
        // required by JPA
    }

    public Message(Long senderId, Long recipientId, String ciphertext, String iv, MessageType type) {
        this.senderId = senderId;
        this.recipientId = recipientId;
        this.ciphertext = ciphertext;
        this.iv = iv;
        this.type = type == null ? MessageType.TEXT : type;
        this.sentAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getSenderId() { return senderId; }
    public Long getRecipientId() { return recipientId; }
    public String getCiphertext() { return ciphertext; }
    public String getIv() { return iv; }
    public MessageType getType() { return type; }
    public Instant getSentAt() { return sentAt; }
    public boolean isDelivered() { return delivered; }
    public void setDelivered(boolean delivered) { this.delivered = delivered; }

    public boolean isReadByRecipient() { return readByRecipient; }
    public void setReadByRecipient(boolean readByRecipient) { this.readByRecipient = readByRecipient; }
}
