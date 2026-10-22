package com.jobagentic.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.io.InputStream;

/**
 * Refuses a request body larger than a stated ceiling.
 *
 * <p>Servlet containers cap multipart uploads and form posts, but a JSON body
 * has no built-in limit. That mattered here: the scorer walks every character it
 * is given, so a single multi-megabyte document could occupy a worker for
 * minutes. The DTO annotations now reject an oversized field, but they run only
 * after the whole body has been read and parsed — the work has already been done
 * by then. This stops it at the door.
 *
 * <p>Two checks, because either alone is insufficient:
 *
 * <ul>
 *   <li>{@code Content-Length}, when the client declares it. Free, and catches
 *       the ordinary case.</li>
 *   <li>A counting stream, when it does not — a chunked request declares
 *       nothing, and a dishonest {@code Content-Length} would sail past the
 *       first check.</li>
 * </ul>
 */
@Component
@Order(1)
public class RequestSizeLimitFilter extends OncePerRequestFilter {

    private final long maxBytes;

    public RequestSizeLimitFilter(
            @Value("${app.max-request-bytes:2097152}") long maxBytes) {
        this.maxBytes = maxBytes;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        // Uploads have their own, larger ceiling in spring.servlet.multipart. A
        // 2 MB cap here would refuse every resume file.
        String contentType = request.getContentType();
        if (contentType != null && contentType.toLowerCase().startsWith("multipart/")) {
            filterChain.doFilter(request, response);
            return;
        }

        long declared = request.getContentLengthLong();
        if (declared > maxBytes) {
            refuse(response);
            return;
        }

        filterChain.doFilter(new CountingRequest(request, maxBytes, response), response);
    }

    private void refuse(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"error\":\"Request too large\","
            + "\"message\":\"That request body is larger than this endpoint accepts.\","
            + "\"status\":413}");
    }

    /**
     * Wraps the input stream so a body that lied about its length is stopped as
     * soon as it crosses the limit, rather than after it has all been read.
     */
    private static final class CountingRequest extends HttpServletRequestWrapper {

        private final long maxBytes;
        private final HttpServletResponse response;

        CountingRequest(HttpServletRequest request, long maxBytes, HttpServletResponse response) {
            super(request);
            this.maxBytes = maxBytes;
            this.response = response;
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            return new CountingStream(super.getInputStream(), maxBytes);
        }

        private static final class CountingStream extends ServletInputStream {

            private final ServletInputStream delegate;
            private final long maxBytes;
            private long read;

            CountingStream(ServletInputStream delegate, long maxBytes) {
                this.delegate = delegate;
                this.maxBytes = maxBytes;
            }

            @Override
            public int read() throws IOException {
                int value = delegate.read();
                if (value != -1 && ++read > maxBytes) {
                    throw new IOException("Request body exceeded the configured limit");
                }
                return value;
            }

            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException {
                int count = delegate.read(buffer, offset, length);
                if (count > 0) {
                    read += count;
                    if (read > maxBytes) {
                        throw new IOException("Request body exceeded the configured limit");
                    }
                }
                return count;
            }

            @Override
            public boolean isFinished() {
                return delegate.isFinished();
            }

            @Override
            public boolean isReady() {
                return delegate.isReady();
            }

            @Override
            public void setReadListener(ReadListener listener) {
                delegate.setReadListener(listener);
            }

            @Override
            public void close() throws IOException {
                delegate.close();
            }
        }
    }
}
