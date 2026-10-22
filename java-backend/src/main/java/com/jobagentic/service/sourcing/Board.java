package com.jobagentic.service.sourcing;

/**
 * One public board to read.
 *
 * <p>The token is the provider's own identifier for the employer, not a
 * credential. These APIs are public: there is no password, cookie or API key
 * involved, and nothing here can be used to act on someone's behalf.
 */
public record Board(String provider, String token, String company) {

    public String label() {
        return provider + ":" + token;
    }
}
