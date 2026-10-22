package com.jobagentic.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Content hashes, hex encoded.
 *
 * <p>Two things are hashed in this application: a resume's text, so unchanged
 * saves do not become versions, and an application packet, so the customer
 * approves exactly the bytes that were prepared. Both need the same guarantee:
 * the hash is a function of the UTF-8 bytes and nothing else — no normalisation,
 * no trimming, no line-ending rewriting.
 */
public final class Hashes {

    private Hashes() {
    }

    public static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            // Every JVM that can run this application is required to provide it.
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }
}
