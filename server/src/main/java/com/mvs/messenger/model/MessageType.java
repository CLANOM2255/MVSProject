package com.mvs.messenger.model;

/**
 * What kind of payload a message carries.
 *
 * The server stores this value but never uses it to interpret the content —
 * the ciphertext stays opaque either way. Only the recipient's client needs
 * to know whether the decrypted bytes are UTF-8 text or a JPEG.
 */
public enum MessageType {
    TEXT,
    IMAGE
}
