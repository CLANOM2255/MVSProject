package com.mvs.messenger.data.model;

public class PublicKeyRequest {

    private final String publicKey;

    public PublicKeyRequest(String publicKey) {
        this.publicKey = publicKey;
    }

    public String getPublicKey() { return publicKey; }
}
