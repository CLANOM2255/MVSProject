package com.mvs.messenger.data.model;

import android.graphics.Bitmap;

/**
 * A message as received from the server.
 *
 * ciphertext holds Base64 AES-256-GCM output. The readable form is produced
 * locally and kept in transient fields, which Gson never serialises — so the
 * plaintext cannot accidentally be sent back over the wire.
 */
public class MessageDto {

    private Long id;
    private Long senderId;
    private Long recipientId;
    private String ciphertext;
    private String iv;
    private MessageType type;
    private long sentAt;

    /** Decrypted text, for TEXT messages. Populated on the device. */
    private transient String plaintext;

    /** Decoded picture, for IMAGE messages. Populated on the device. */
    private transient Bitmap image;

    /** True when decryption failed and nothing can be shown. */
    private transient boolean undecryptable;

    public Long getId() { return id; }
    public Long getSenderId() { return senderId; }
    public Long getRecipientId() { return recipientId; }
    public String getCiphertext() { return ciphertext; }
    public String getIv() { return iv; }
    public long getSentAt() { return sentAt; }

    public MessageType getType() {
        return type == null ? MessageType.TEXT : type;
    }

    public String getPlaintext() { return plaintext; }
    public void setPlaintext(String plaintext) { this.plaintext = plaintext; }

    public Bitmap getImage() { return image; }
    public void setImage(Bitmap image) { this.image = image; }

    public boolean isUndecryptable() { return undecryptable; }
    public void setUndecryptable(boolean undecryptable) { this.undecryptable = undecryptable; }

    public boolean isImage() {
        return getType() == MessageType.IMAGE;
    }
}
