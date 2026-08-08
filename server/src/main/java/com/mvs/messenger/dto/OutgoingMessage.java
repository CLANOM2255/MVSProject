package com.mvs.messenger.dto;

import com.mvs.messenger.model.MessageType;

/**
 * What a client pushes over the WebSocket.
 * The server treats ciphertext as an opaque blob: store it, route it, forget it.
 */
public class OutgoingMessage {

    private Long recipientId;
    private String ciphertext;
    private String iv;
    private MessageType type;

    public Long getRecipientId() { return recipientId; }
    public void setRecipientId(Long recipientId) { this.recipientId = recipientId; }

    public String getCiphertext() { return ciphertext; }
    public void setCiphertext(String ciphertext) { this.ciphertext = ciphertext; }

    public String getIv() { return iv; }
    public void setIv(String iv) { this.iv = iv; }

    public MessageType getType() { return type; }
    public void setType(MessageType type) { this.type = type; }
}
