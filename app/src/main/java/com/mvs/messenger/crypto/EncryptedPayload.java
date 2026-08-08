package com.mvs.messenger.crypto;

/**
 * The result of encryption: exactly what travels to the server.
 * Neither field is reversible without the session key.
 */
public class EncryptedPayload {

    private final String ciphertext;
    private final String iv;

    public EncryptedPayload(String ciphertext, String iv) {
        this.ciphertext = ciphertext;
        this.iv = iv;
    }

    /** Ciphertext including the GCM authentication tag, Base64 encoded. */
    public String getCiphertext() { return ciphertext; }

    /** 12-byte initialization vector, Base64 encoded. Fresh for every message. */
    public String getIv() { return iv; }
}
