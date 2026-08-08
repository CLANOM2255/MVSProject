package com.mvs.messenger.data.model;

/** What the client pushes into the socket. */
public class OutgoingMessage {

    private final Long recipientId;
    private final String ciphertext;
    private final String iv;
    private final MessageType type;

    public OutgoingMessage(Long recipientId, String ciphertext, String iv, MessageType type) {
        this.recipientId = recipientId;
        this.ciphertext = ciphertext;
        this.iv = iv;
        this.type = type;
    }

    public Long getRecipientId() { return recipientId; }
    public String getCiphertext() { return ciphertext; }
    public String getIv() { return iv; }
    public MessageType getType() { return type; }
}
