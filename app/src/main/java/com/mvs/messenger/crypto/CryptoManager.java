package com.mvs.messenger.crypto;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import javax.crypto.SecretKey;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Android-facing wrapper around CryptoBox: owns key storage and session caching.
 *
 * === Where the private key lives ===
 *
 * In EncryptedSharedPreferences. The backing file is encrypted with AES-256-GCM
 * under a master key held in the Android Keystore, which means the master key
 * sits in the TEE or a dedicated security chip and cannot be exported, even on
 * a rooted device.
 *
 * Why the EC pair is not generated inside the Keystore itself: Keystore support
 * for ECDH key agreement (KeyProperties.PURPOSE_AGREE_KEY) landed in API 31,
 * while this project targets API 26 and up. The chosen approach works on every
 * supported version; the trade-off is that the private key is briefly present
 * in process memory while the shared secret is computed.
 *
 * === Why keys are stored per account and survive logout ===
 *
 * Keys are namespaced by user id and are NOT erased when the user logs out.
 * An earlier version wiped them, which was too blunt: signing out and back in
 * regenerated the pair, and every previous message — including the user's own —
 * became permanently unreadable. A key pair identifies "this account on this
 * device", so it has to outlive a session. Reaching it still requires the
 * account password, and the file itself is encrypted under hardware-backed
 * storage, so keeping it is not a meaningful weakening.
 *
 * Erasing keys deliberately is still possible through forgetAccount().
 */
public class CryptoManager {

    private static final String TAG = "MVS-Crypto";
    private static final String PREFS_NAME = "mvs_secure_keys";
    private static final String PRIVATE_PREFIX = "private_key_";
    private static final String PUBLIC_PREFIX = "public_key_";

    private static CryptoManager instance;

    private final SharedPreferences prefs;

    /** Session keys per peer. ECDH is not cheap, so derive once and keep it. */
    private final Map<Long, SecretKey> sessionKeys = new ConcurrentHashMap<>();

    /** Whose keys the session cache currently belongs to. */
    private long currentUserId = -1;

    /**
     * A pair generated during sign-up, before the server has assigned an id.
     * Held in memory only, and persisted once registration succeeds — so a
     * failed sign-up leaves no orphaned key behind.
     */
    private KeyPair pendingPair;

    private CryptoManager(Context context) {
        try {
            MasterKey masterKey = new MasterKey.Builder(context.getApplicationContext())
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build();

            prefs = EncryptedSharedPreferences.create(
                    context.getApplicationContext(),
                    PREFS_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            );
        } catch (Exception e) {
            throw new IllegalStateException("Could not open the secure key store", e);
        }
    }

    public static synchronized CryptoManager getInstance(Context context) {
        if (instance == null) {
            instance = new CryptoManager(context);
        }
        return instance;
    }

    // ------------------------------------------------------------------
    //  Registration
    // ------------------------------------------------------------------

    /**
     * Generates a pair for a sign-up that has not happened yet and returns the
     * public half to send with the form. Nothing is written to disk until
     * commitPendingKeyPair is called with the id the server assigned.
     */
    public synchronized String prepareKeyPairForRegistration() throws GeneralSecurityException {
        pendingPair = CryptoBox.generateKeyPair();
        return CryptoBox.encodePublicKey(pendingPair.getPublic());
    }

    public synchronized void commitPendingKeyPair(long userId) {
        if (pendingPair == null) {
            return;
        }
        store(userId, pendingPair);
        pendingPair = null;
        Log.i(TAG, "Key pair stored for user " + userId);
    }

    // ------------------------------------------------------------------
    //  Existing account
    // ------------------------------------------------------------------

    public boolean hasKeyPair(long userId) {
        return prefs.getString(PRIVATE_PREFIX + userId, null) != null;
    }

    /**
     * Returns this account's public key on this device, generating a pair the
     * first time. Called after login and whenever the contact list opens, so a
     * device that was already signed in before keys existed still publishes one.
     */
    public synchronized String ensureKeyPair(long userId) throws GeneralSecurityException {
        switchUser(userId);

        String existing = prefs.getString(PUBLIC_PREFIX + userId, null);
        if (existing != null && hasKeyPair(userId)) {
            return existing;
        }

        Log.i(TAG, "Generating a new EC P-256 key pair for user " + userId);
        KeyPair pair = CryptoBox.generateKeyPair();
        store(userId, pair);
        return CryptoBox.encodePublicKey(pair.getPublic());
    }

    public String getPublicKey(long userId) {
        return prefs.getString(PUBLIC_PREFIX + userId, null);
    }

    /**
     * Deletes one account's keys from this device. Not called on logout —
     * only when the user explicitly wants this device to forget the account.
     * Any conversation encrypted with that pair becomes unreadable afterwards.
     */
    public synchronized void forgetAccount(long userId) {
        prefs.edit()
                .remove(PRIVATE_PREFIX + userId)
                .remove(PUBLIC_PREFIX + userId)
                .apply();
        sessionKeys.clear();
    }

    private void store(long userId, KeyPair pair) {
        prefs.edit()
                .putString(PUBLIC_PREFIX + userId, CryptoBox.encodePublicKey(pair.getPublic()))
                .putString(PRIVATE_PREFIX + userId, CryptoBox.encodePrivateKey(pair.getPrivate()))
                .apply();
        sessionKeys.clear();
    }

    /** Derived session keys belong to one account and must not leak into another. */
    private void switchUser(long userId) {
        if (currentUserId != userId) {
            sessionKeys.clear();
            currentUserId = userId;
        }
    }

    private PrivateKey loadPrivateKey(long userId) throws GeneralSecurityException {
        String base64 = prefs.getString(PRIVATE_PREFIX + userId, null);
        if (base64 == null) {
            throw new GeneralSecurityException("No private key on this device for user " + userId);
        }
        return CryptoBox.decodePrivateKey(base64);
    }

    // ------------------------------------------------------------------
    //  Per-peer session
    // ------------------------------------------------------------------

    /**
     * Derives and caches the shared key for a conversation. Always recomputes,
     * so a peer who rotated their key is picked up on the next chat open.
     */
    public void openSession(long myId, long peerId, String peerPublicKeyBase64)
            throws GeneralSecurityException {

        if (peerPublicKeyBase64 == null || peerPublicKeyBase64.isEmpty()) {
            throw new GeneralSecurityException("Peer has no public key");
        }

        switchUser(myId);

        PrivateKey myPrivate = loadPrivateKey(myId);
        PublicKey peerPublic = CryptoBox.decodePublicKey(peerPublicKeyBase64);

        SecretKey sessionKey = CryptoBox.deriveSessionKey(
                myPrivate,
                peerPublic,
                CryptoBox.conversationInfo(myId, peerId)
        );

        sessionKeys.put(peerId, sessionKey);
        Log.i(TAG, "Session key ready for peer " + peerId);
    }

    public boolean hasSession(long peerId) {
        return sessionKeys.containsKey(peerId);
    }

    public EncryptedPayload encrypt(long peerId, String plaintext) throws GeneralSecurityException {
        return CryptoBox.encrypt(requireSession(peerId), plaintext);
    }

    /**
     * Decrypts an inbound payload. Never throws: one unreadable message must not
     * take down the whole conversation view.
     *
     * @return the plaintext, or null when it cannot be recovered
     */
    public String decryptOrNull(long peerId, String ciphertext, String iv) {
        if (iv == null || iv.isEmpty()) {
            // An empty IV marks an unencrypted payload, possible only from an
            // earlier protocol revision. Surface it rather than crash.
            return ciphertext;
        }

        try {
            return CryptoBox.decrypt(requireSession(peerId), ciphertext, iv);
        } catch (Exception e) {
            Log.w(TAG, "Could not decrypt message", e);
            return null;
        }
    }

    private SecretKey requireSession(long peerId) throws GeneralSecurityException {
        SecretKey key = sessionKeys.get(peerId);
        if (key == null) {
            throw new GeneralSecurityException("No open session with peer " + peerId);
        }
        return key;
    }
}
