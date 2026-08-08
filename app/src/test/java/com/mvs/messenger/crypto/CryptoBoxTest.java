package com.mvs.messenger.crypto;

import org.junit.Test;

import javax.crypto.AEADBadTagException;
import javax.crypto.SecretKey;
import java.security.KeyPair;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.fail;

/**
 * Tests for the cryptographic core.
 *
 * These are plain JVM tests: CryptoBox has no Android dependency, so the whole
 * suite runs in well under a second with no emulator involved.
 *
 * Run with ./gradlew test, or right-click the class in the IDE.
 */
public class CryptoBoxTest {

    private static final byte[] INFO = CryptoBox.conversationInfo(1L, 2L);

    /** The baseline guarantee: encrypt, decrypt, get the original back. */
    @Test
    public void encryptThenDecrypt_returnsOriginalText() throws Exception {
        SecretKey key = sessionKeyBetweenTwoParties();
        String original = "Nobody except the recipient should be able to read this.";

        EncryptedPayload payload = CryptoBox.encrypt(key, original);

        assertEquals(original, CryptoBox.decrypt(key, payload.getCiphertext(), payload.getIv()));
    }

    /** The ciphertext must not contain the plaintext in any recognisable form. */
    @Test
    public void ciphertext_doesNotLeakPlaintext() throws Exception {
        SecretKey key = sessionKeyBetweenTwoParties();
        String secret = "SuperSecretPassword123";

        EncryptedPayload payload = CryptoBox.encrypt(key, secret);

        assertFalse("Ciphertext leaks the plaintext", payload.getCiphertext().contains(secret));
    }

    /**
     * A core property of GCM with random IVs: the same text under the same key
     * encrypts differently every time. Without it an observer could tell that the
     * same message was sent twice.
     */
    @Test
    public void sameText_producesDifferentCiphertextEveryTime() throws Exception {
        SecretKey key = sessionKeyBetweenTwoParties();

        Set<String> ciphertexts = new HashSet<>();
        Set<String> ivs = new HashSet<>();

        for (int i = 0; i < 100; i++) {
            EncryptedPayload payload = CryptoBox.encrypt(key, "identical text");
            ciphertexts.add(payload.getCiphertext());
            ivs.add(payload.getIv());
        }

        assertEquals("Ciphertexts repeated", 100, ciphertexts.size());
        assertEquals("IVs repeated — a critical GCM failure", 100, ivs.size());
    }

    /** The point of ECDH: both sides reach the same key without transmitting it. */
    @Test
    public void ecdh_bothSidesDeriveIdenticalKey() throws Exception {
        KeyPair alice = CryptoBox.generateKeyPair();
        KeyPair bob = CryptoBox.generateKeyPair();

        SecretKey aliceKey = CryptoBox.deriveSessionKey(alice.getPrivate(), bob.getPublic(), INFO);
        SecretKey bobKey = CryptoBox.deriveSessionKey(bob.getPrivate(), alice.getPublic(), INFO);

        assertArrayEquals("The two sides derived different keys",
                aliceKey.getEncoded(), bobKey.getEncoded());
        assertEquals("Key must be 256-bit", 32, aliceKey.getEncoded().length);
    }

    /** Full round trip across two participants. */
    @Test
    public void aliceEncrypts_bobDecrypts() throws Exception {
        KeyPair alice = CryptoBox.generateKeyPair();
        KeyPair bob = CryptoBox.generateKeyPair();

        SecretKey aliceKey = CryptoBox.deriveSessionKey(alice.getPrivate(), bob.getPublic(), INFO);
        SecretKey bobKey = CryptoBox.deriveSessionKey(bob.getPrivate(), alice.getPublic(), INFO);

        String message = "Meeting at 19:00";
        EncryptedPayload payload = CryptoBox.encrypt(aliceKey, message);

        assertEquals(message, CryptoBox.decrypt(bobKey, payload.getCiphertext(), payload.getIv()));
    }

    /** An outsider holding their own key pair cannot read the conversation. */
    @Test
    public void thirdParty_cannotDecrypt() throws Exception {
        KeyPair alice = CryptoBox.generateKeyPair();
        KeyPair bob = CryptoBox.generateKeyPair();
        KeyPair eve = CryptoBox.generateKeyPair();

        SecretKey aliceKey = CryptoBox.deriveSessionKey(alice.getPrivate(), bob.getPublic(), INFO);
        SecretKey eveKey = CryptoBox.deriveSessionKey(eve.getPrivate(), alice.getPublic(), INFO);

        EncryptedPayload payload = CryptoBox.encrypt(aliceKey, "confidential");

        try {
            CryptoBox.decrypt(eveKey, payload.getCiphertext(), payload.getIv());
            fail("A foreign key must not work");
        } catch (AEADBadTagException expected) {
            // correct behaviour
        }
    }

    /**
     * Authenticity, not just confidentiality: GCM signs as well as encrypts, so
     * flipping one bit of ciphertext makes decryption fail outright.
     */
    @Test
    public void tamperedCiphertext_isRejected() throws Exception {
        SecretKey key = sessionKeyBetweenTwoParties();
        EncryptedPayload payload = CryptoBox.encrypt(key, "transfer 100 dollars");

        byte[] bytes = java.util.Base64.getDecoder().decode(payload.getCiphertext());
        bytes[0] ^= 0x01;   // corrupt exactly one bit
        String tampered = java.util.Base64.getEncoder().encodeToString(bytes);

        try {
            CryptoBox.decrypt(key, tampered, payload.getIv());
            fail("Tampered ciphertext must not decrypt");
        } catch (AEADBadTagException expected) {
            // GCM did its job
        }
    }

    /** A tampered IV must fail too, not silently produce garbage. */
    @Test
    public void tamperedIv_isRejected() throws Exception {
        SecretKey key = sessionKeyBetweenTwoParties();
        EncryptedPayload payload = CryptoBox.encrypt(key, "confidential");

        byte[] iv = java.util.Base64.getDecoder().decode(payload.getIv());
        iv[0] ^= 0x01;
        String tampered = java.util.Base64.getEncoder().encodeToString(iv);

        try {
            CryptoBox.decrypt(key, payload.getCiphertext(), tampered);
            fail("Tampered IV must not decrypt");
        } catch (AEADBadTagException expected) {
            // correct behaviour
        }
    }

    /** One shared secret must yield different keys for different conversations. */
    @Test
    public void differentConversations_produceDifferentKeys() throws Exception {
        KeyPair alice = CryptoBox.generateKeyPair();
        KeyPair bob = CryptoBox.generateKeyPair();

        SecretKey keyForPair12 = CryptoBox.deriveSessionKey(
                alice.getPrivate(), bob.getPublic(), CryptoBox.conversationInfo(1L, 2L));
        SecretKey keyForPair17 = CryptoBox.deriveSessionKey(
                alice.getPrivate(), bob.getPublic(), CryptoBox.conversationInfo(1L, 7L));

        assertNotEquals(
                java.util.Base64.getEncoder().encodeToString(keyForPair12.getEncoded()),
                java.util.Base64.getEncoder().encodeToString(keyForPair17.getEncoded()));
    }

    /** The conversation context must not depend on who opened the chat. */
    @Test
    public void conversationInfo_isSymmetric() {
        assertArrayEquals(CryptoBox.conversationInfo(5L, 9L), CryptoBox.conversationInfo(9L, 5L));
    }

    /** Keys must survive a Base64 round trip, since that is how they are stored. */
    @Test
    public void keys_surviveEncodingRoundtrip() throws Exception {
        KeyPair original = CryptoBox.generateKeyPair();

        String publicBase64 = CryptoBox.encodePublicKey(original.getPublic());
        String privateBase64 = CryptoBox.encodePrivateKey(original.getPrivate());

        assertArrayEquals(original.getPublic().getEncoded(),
                CryptoBox.decodePublicKey(publicBase64).getEncoded());
        assertArrayEquals(original.getPrivate().getEncoded(),
                CryptoBox.decodePrivateKey(privateBase64).getEncoded());
    }

    /** Unicode and long payloads must not break encryption. */
    @Test
    public void handlesUnicodeAndLongText() throws Exception {
        SecretKey key = sessionKeyBetweenTwoParties();
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < 500; i++) {
            builder.append("Test тест 测试 ").append(i).append(' ');
        }
        String longText = builder.toString();

        EncryptedPayload payload = CryptoBox.encrypt(key, longText);

        assertEquals(longText, CryptoBox.decrypt(key, payload.getCiphertext(), payload.getIv()));
    }

    /**
     * Images are sent as Base64 through the very same primitive, so a payload of
     * image-like size must round-trip correctly.
     */
    @Test
    public void handlesImageSizedPayload() throws Exception {
        SecretKey key = sessionKeyBetweenTwoParties();

        byte[] fakeJpeg = new byte[600 * 1024];
        new java.util.Random(42).nextBytes(fakeJpeg);
        String base64Image = java.util.Base64.getEncoder().encodeToString(fakeJpeg);

        EncryptedPayload payload = CryptoBox.encrypt(key, base64Image);

        assertEquals(base64Image, CryptoBox.decrypt(key, payload.getCiphertext(), payload.getIv()));
    }

    private SecretKey sessionKeyBetweenTwoParties() throws Exception {
        KeyPair alice = CryptoBox.generateKeyPair();
        KeyPair bob = CryptoBox.generateKeyPair();
        return CryptoBox.deriveSessionKey(alice.getPrivate(), bob.getPublic(), INFO);
    }
}
