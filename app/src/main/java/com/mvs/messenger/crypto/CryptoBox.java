package com.mvs.messenger.crypto;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * The cryptographic core of the messenger.
 *
 * Deliberately free of any Android dependency, which is what allows it to be
 * covered by plain JVM unit tests that run in milliseconds without an emulator.
 * Everything platform-specific — key storage, contexts — lives in CryptoManager.
 *
 * === Scheme ===
 *
 *   1. Every user holds an EC key pair on curve P-256 (secp256r1). The private
 *      half never leaves the device; the public half is published to the server.
 *
 *   2. To message Bob, Alice performs ECDH with her private key and Bob's public
 *      key. Bob mirrors the operation. Elliptic curve arithmetic guarantees both
 *      arrive at the same shared secret without it ever crossing the network.
 *
 *   3. That secret is run through HKDF-SHA256 and becomes a 256-bit AES key bound
 *      to this specific pair of participants.
 *
 *   4. Each message is encrypted with AES-256-GCM under a fresh random IV. GCM
 *      provides authenticity as well as confidentiality: flipping a single bit of
 *      ciphertext makes decryption fail rather than silently return garbage.
 *
 * === Honest gaps ===
 *
 *   No forward secrecy. Keys are static for the lifetime of the account, so a
 *   leaked private key exposes the entire history. Signal solves this with the
 *   Double Ratchet, deriving a new key per message. This is a deliberate
 *   simplification, not an oversight.
 *
 *   No key authenticity check. Public keys are taken from the server as-is, so a
 *   malicious server could substitute its own and mount a man-in-the-middle
 *   attack. Real messengers guard against this with fingerprint verification —
 *   WhatsApp's security code, Signal's QR scan.
 */
public final class CryptoBox {

    private static final String KEY_ALGORITHM = "EC";
    private static final String CURVE = "secp256r1";        // also known as NIST P-256
    private static final String KEY_AGREEMENT = "ECDH";
    private static final String CIPHER = "AES/GCM/NoPadding";

    private static final int AES_KEY_BYTES = 32;            // 256 bits
    private static final int GCM_IV_BYTES = 12;             // NIST recommendation for GCM
    private static final int GCM_TAG_BITS = 128;            // longest available tag

    private static final byte[] HKDF_SALT =
            "MVS-Messenger-HKDF-Salt-v1".getBytes(StandardCharsets.UTF_8);

    private static final SecureRandom RANDOM = new SecureRandom();

    private CryptoBox() {
    }

    // ------------------------------------------------------------------
    //  Key pair
    // ------------------------------------------------------------------

    public static KeyPair generateKeyPair() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance(KEY_ALGORITHM);
        generator.initialize(new ECGenParameterSpec(CURVE), RANDOM);
        return generator.generateKeyPair();
    }

    /** X.509 encoded, Base64 wrapped — the form published to the server. */
    public static String encodePublicKey(PublicKey key) {
        return Base64.getEncoder().encodeToString(key.getEncoded());
    }

    /** PKCS#8 encoded, Base64 wrapped — the form kept on the device. */
    public static String encodePrivateKey(PrivateKey key) {
        return Base64.getEncoder().encodeToString(key.getEncoded());
    }

    public static PublicKey decodePublicKey(String base64) throws GeneralSecurityException {
        byte[] bytes = Base64.getDecoder().decode(base64);
        return KeyFactory.getInstance(KEY_ALGORITHM).generatePublic(new X509EncodedKeySpec(bytes));
    }

    public static PrivateKey decodePrivateKey(String base64) throws GeneralSecurityException {
        byte[] bytes = Base64.getDecoder().decode(base64);
        return KeyFactory.getInstance(KEY_ALGORITHM).generatePrivate(new PKCS8EncodedKeySpec(bytes));
    }

    // ------------------------------------------------------------------
    //  Shared key
    // ------------------------------------------------------------------

    /**
     * HKDF context for a conversation. Ids are sorted so both participants
     * build the identical string regardless of who initiated.
     */
    public static byte[] conversationInfo(long userA, long userB) {
        long low = Math.min(userA, userB);
        long high = Math.max(userA, userB);
        return ("MVS-Messenger-v1:" + low + ":" + high).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * ECDH followed by HKDF: our private half plus their public half yields a
     * symmetric AES-256 key. The peer derives byte-for-byte the same key.
     */
    public static SecretKey deriveSessionKey(PrivateKey myPrivateKey,
                                             PublicKey peerPublicKey,
                                             byte[] info) throws GeneralSecurityException {

        KeyAgreement agreement = KeyAgreement.getInstance(KEY_AGREEMENT);
        agreement.init(myPrivateKey);
        agreement.doPhase(peerPublicKey, true);

        byte[] sharedSecret = agreement.generateSecret();

        byte[] keyBytes = Hkdf.derive(sharedSecret, HKDF_SALT, info, AES_KEY_BYTES);

        java.util.Arrays.fill(sharedSecret, (byte) 0);   // do not leave the secret on the heap

        return new SecretKeySpec(keyBytes, "AES");
    }

    // ------------------------------------------------------------------
    //  Encryption
    // ------------------------------------------------------------------

    public static EncryptedPayload encrypt(SecretKey key, String plaintext)
            throws GeneralSecurityException {

        // A fresh IV per message. Reusing an IV under GCM is catastrophic: two
        // messages sharing one IV reveal the XOR of their plaintexts and allow
        // the authentication tag to be forged.
        byte[] iv = new byte[GCM_IV_BYTES];
        RANDOM.nextBytes(iv);

        Cipher cipher = Cipher.getInstance(CIPHER);
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));

        byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

        return new EncryptedPayload(
                Base64.getEncoder().encodeToString(ciphertext),
                Base64.getEncoder().encodeToString(iv)
        );
    }

    /**
     * @throws javax.crypto.AEADBadTagException when the ciphertext was tampered
     *         with or the key is wrong. That is GCM working as intended, not a bug.
     */
    public static String decrypt(SecretKey key, String ciphertextBase64, String ivBase64)
            throws GeneralSecurityException {

        byte[] iv = Base64.getDecoder().decode(ivBase64);
        byte[] ciphertext = Base64.getDecoder().decode(ciphertextBase64);

        Cipher cipher = Cipher.getInstance(CIPHER);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));

        return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
    }
}
