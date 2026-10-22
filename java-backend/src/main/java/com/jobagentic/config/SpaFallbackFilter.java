package com.jobagentic.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Serves the single-page app for client-side routes.
 *
 * <p>When the frontend is bundled into this application (the Docker image does
 * that), a deep link such as {@code /pricing} has no file behind it and would
 * 404. This forwards anything that is not an API call, an OAuth route or a real
 * asset to {@code index.html}, which is where the client router takes over.
 *
 * <p>If no site is bundled — the usual case in development, where Vite serves
 * it — the filter does nothing at all.
 */
@Component
public class SpaFallbackFilter extends OncePerRequestFilter {

    private static final Logger logger = LoggerFactory.getLogger(SpaFallbackFilter.class);

    /** Prefixes that must never be answered with the site. */
    private static final String[] RESERVED_PREFIXES = {
        "/api", "/oauth2", "/login/oauth2", "/error"
    };

    private final ResourceLoader resourceLoader;
    private final boolean siteBundled;

    public SpaFallbackFilter(ResourceLoader resourceLoader) {
        this.resourceLoader = resourceLoader;
        this.siteBundled = resourceLoader.getResource("classpath:/static/index.html").exists();
        if (siteBundled) {
            logger.info("A bundled site was found; unknown paths will be served index.html.");
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI();

        if (!siteBundled
                || !"GET".equals(request.getMethod())
                || isReserved(path)
                || looksLikeAFile(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        // A real asset (or directory) on the classpath wins over the fallback.
        //
        // The path is cleaned before it is joined to the prefix. Tomcat already
        // rejects an encoded ".." with a 400, but this filter is the thing
        // composing a resource path out of request data, so it does not lean on
        // the container to make that safe. A path that normalises to something
        // outside /static is not an asset and never will be.
        String cleaned = clean(path);
        if (cleaned == null) {
            filterChain.doFilter(request, response);
            return;
        }

        Resource requested = resourceLoader.getResource("classpath:/static" + cleaned);
        if (requested.exists()) {
            filterChain.doFilter(request, response);
            return;
        }

        request.getRequestDispatcher("/index.html").forward(request, response);
    }

    /**
     * The path with {@code .} and {@code ..} segments resolved, or null if the
     * result would climb out of the site root. Package-private so a test can
     * drive it directly.
     */
    static String clean(String path) {
        String[] segments = path.split("/");
        java.util.Deque<String> resolved = new java.util.ArrayDeque<>();

        for (String segment : segments) {
            if (segment.isEmpty() || segment.equals(".")) {
                continue;
            }
            if (segment.equals("..")) {
                if (resolved.isEmpty()) {
                    return null;
                }
                resolved.removeLast();
                continue;
            }
            // A backslash is a separator on Windows and a valid filename
            // character on Unix; either way it has no business in a URL path
            // this app serves from the classpath.
            if (segment.indexOf('\\') >= 0 || segment.indexOf('\0') >= 0) {
                return null;
            }
            resolved.addLast(segment);
        }

        return "/" + String.join("/", resolved);
    }

    private boolean isReserved(String path) {
        for (String prefix : RESERVED_PREFIXES) {
            if (path.equals(prefix) || path.startsWith(prefix + "/")) {
                return true;
            }
        }
        return false;
    }

    private boolean looksLikeAFile(String path) {
        int lastSlash = path.lastIndexOf('/');
        return path.indexOf('.', lastSlash + 1) >= 0;
    }
}
