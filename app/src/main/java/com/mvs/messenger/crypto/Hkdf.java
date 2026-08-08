package com.mvs.messenger.crypto;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.util.Arrays;

/**
 * HKDF over HMAC-SHA256, per RFC 5869.
 *
 * Why this is needed even though ECDH already yields 32 bytes: the raw ECDH
 * output is a coordinate of a point on the curve, not a uniformly distributed
 * random string. It carries mathematical structure and is not suitable as an
 * AES key directly. HKDF spreads that entropy evenly and lets the key be bound
 * to a context, so one shared secret can safely produce distinct keys for
 * distinct purposes.
 *
 * The JDK ships no HKDF, and pulling in a crypto library for thirty lines of
 * well-specified code is not a reasonable trade. Verified against the RFC vectors.
 */
final class Hkdf {

    private static final String HMAC = "HmacSHA256";
    private static final int HASH_LENGTH = 32;

    private Hkdf() {
    }

    /**
     * @param ikm          input keying material, here the ECDH shared secret
     * @param salt         optional salt; null or empty falls back to zeros
     * @param info         context binding the key to a specific conversation
     * @param outputLength number of key bytes required
     */
    static byte[] derive(byte[] ikm, byte[] salt, byte[] info, int outputLength)
            throws GeneralSecurityException {

        if (outputLength > 255 * HASH_LENGTH) {
            throw new IllegalArgumentException("HKDF cannot produce more than 255 * HashLen bytes");
        }

        byte[] actualSalt = (salt == null || salt.length == 0) ? new byte[HASH_LENGTH] : salt;

        // Extract: turn non-uniform input into a pseudorandom key
        byte[] prk = hmac(actualSalt, ikm);

        // Expand: stretch that key to the requested length
        byte[] output = new byte[outputLength];
        byte[] block = new byte[0];
        int position = 0;
        byte counter = 1;

        while (position < outputLength) {
            byte[] input = concat(block, info, new byte[]{counter});
            block = hmac(prk, input);

            int toCopy = Math.min(block.length, outputLength - position);
            System.arraycopy(block, 0, output, position, toCopy);
            position += toCopy;
            counter++;
        }

        Arrays.fill(prk, (byte) 0);
        return output;
    }

    private static byte[] hmac(byte[] key, byte[] data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance(HMAC);
        mac.init(new SecretKeySpec(key, HMAC));
        return mac.doFinal(data);
    }

    private static byte[] concat(byte[]... parts) {
        int total = 0;
        for (byte[] part : parts) {
            total += part.length;
        }
        byte[] result = new byte[total];
        int offset = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, result, offset, part.length);
            offset += part.length;
        }
        return result;
    }
}
