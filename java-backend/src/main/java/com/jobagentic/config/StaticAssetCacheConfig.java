package com.jobagentic.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Duration;

/**
 * Cache headers for the built site.
 *
 * <p>Vite fingerprints every file under {@code /assets}, so a file's name
 * changes when its contents do. Those files can therefore be cached for a year
 * and marked immutable: a returning visitor re-downloads nothing, and a deploy
 * is still picked up because the HTML points at new names.
 *
 * <p>Fonts keep stable names, so they get a shorter cache rather than an
 * immutable one. {@code index.html} is deliberately not handled here - the shell
 * has no fingerprint, and caching it would keep a returning browser on the old
 * build.
 */
@Configuration
public class StaticAssetCacheConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/assets/**")
            .addResourceLocations("classpath:/static/assets/")
            .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());

        registry.addResourceHandler("/fonts/**")
            .addResourceLocations("classpath:/static/fonts/")
            .setCacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic());
    }
}
