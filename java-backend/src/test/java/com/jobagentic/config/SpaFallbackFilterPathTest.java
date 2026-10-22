package com.jobagentic.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The SPA fallback composes a classpath resource path out of a request URI, so
 * the ".." question belongs to it rather than to the container. These are the
 * paths that were tried against a running server.
 */
class SpaFallbackFilterPathTest {

    @Test
    void keepsAnOrdinaryPath() {
        assertEquals("/pricing", SpaFallbackFilter.clean("/pricing"));
        assertEquals("/evaluate", SpaFallbackFilter.clean("/evaluate"));
        assertEquals("/report", SpaFallbackFilter.clean("/report"));
        assertEquals("/", SpaFallbackFilter.clean("/"));
    }

    @Test
    void resolvesHarmlessDotsAway() {
        assertEquals("/pricing", SpaFallbackFilter.clean("/./pricing"));
        assertEquals("/pricing", SpaFallbackFilter.clean("/a/../pricing"));
    }

    @Test
    void refusesToClimbOutOfTheSiteRoot() {
        assertNull(SpaFallbackFilter.clean("/../application.properties"));
        assertNull(SpaFallbackFilter.clean("/../../../etc/passwd"));
        assertNull(SpaFallbackFilter.clean("/a/../../b"));
        assertNull(SpaFallbackFilter.clean("/../../"));
    }

    /**
     * An encoded ".." is not a ".." segment at all — it stays a literal filename
     * under /static, where nothing by that name exists. It must not be decoded
     * into a traversal.
     */
    @Test
    void treatsAnEncodedDotDotAsAnOrdinarySegment() {
        assertEquals("/..%2f..%2fapplication.properties",
            SpaFallbackFilter.clean("/..%2f..%2fapplication.properties"));
        assertEquals("/%2e%2e/%2e%2e/application.properties",
            SpaFallbackFilter.clean("/%2e%2e/%2e%2e/application.properties"));
    }

    @Test
    void refusesBackslashesAndNul() {
        assertNull(SpaFallbackFilter.clean("/..\\..\\application.properties"));
        assertNull(SpaFallbackFilter.clean("/a\\b"));
        assertNull(SpaFallbackFilter.clean("/a\u0000b"));
    }
}
