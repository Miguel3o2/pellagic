package com.jobagentic.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A hashed asset may be cached forever; a font with a stable name may not.
 * Getting this backwards either re-downloads the bundle on every visit or pins
 * a returning browser to a font that no longer exists.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StaticAssetCacheTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void aFingerprintedAssetIsCachedForAYearAndMarkedImmutable() throws Exception {
        mvc.perform(get("/assets/cache-probe.js"))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", containsString("max-age=31536000")))
            .andExpect(header().string("Cache-Control", containsString("immutable")))
            .andExpect(header().string("Cache-Control", containsString("public")));
    }

    @Test
    void aFontWithAStableNameGetsAShorterCache() throws Exception {
        mvc.perform(get("/fonts/cache-probe.woff2"))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", containsString("max-age=2592000")))
            .andExpect(header().string("Cache-Control", containsString("public")));
    }
}
