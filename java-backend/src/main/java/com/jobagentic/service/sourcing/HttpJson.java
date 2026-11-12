package com.jobagentic.service.sourcing;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * The narrow HTTP contract the board clients need: GET a JSON document, with a
 * response ceiling and an honest failure.
 *
 * <p>The ceiling matters because these are third-party endpoints. A board that
 * starts streaming an unbounded body, or a proxy that returns an error page
 * forever, must not be able to grow this process until it dies. One board
 * failing is reported and skipped; it is not allowed to take the refresh down.
 */
public final class HttpJson {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);

    /** Comfortably above the largest board seen; small enough to bound memory. */
    private static final int DEFAULT_MAX_BYTES = 32 * 1024 * 1024;

    private HttpJson() {
    }

    public static HttpClient client() {
        return HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    }

    public static String get(HttpClient client, URI uri) {
        return get(client, uri, DEFAULT_MAX_BYTES);
    }

    public static String get(HttpClient client, URI uri, int maxBytes) {
        return get(client, uri, Map.of(), maxBytes);
    }

    public static String get(HttpClient client, URI uri, Map<String, String> headers) {
        return get(client, uri, headers, DEFAULT_MAX_BYTES);
    }

    /**
     * A GET with caller-supplied headers. Careerjet authenticates with Basic
     * auth and requires a Referer naming the registered publisher page, so the
     * shared client must be able to carry both without each caller rebuilding
     * the request.
     */
    public static String get(HttpClient client, URI uri, Map<String, String> headers, int maxBytes) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
            .timeout(REQUEST_TIMEOUT)
            .header("Accept", "application/json")
            .GET();
        boolean hasUserAgent = false;
        if (headers != null) {
            for (Map.Entry<String, String> header : headers.entrySet()) {
                if ("User-Agent".equalsIgnoreCase(header.getKey())) {
                    hasUserAgent = true;
                }
                builder.header(header.getKey(), header.getValue());
            }
        }
        if (!hasUserAgent) {
            builder.header("User-Agent", "Pelagic/1.0");
        }
        return send(client, builder.build(), uri, maxBytes);
    }

    /** Jooble's search API takes a JSON body, so the same ceiling applies to a POST. */
    public static String postJson(HttpClient client, URI uri, String json) {
        return postJson(client, uri, json, DEFAULT_MAX_BYTES);
    }

    public static String postJson(HttpClient client, URI uri, String json, int maxBytes) {
        HttpRequest request = HttpRequest.newBuilder(uri)
            .timeout(REQUEST_TIMEOUT)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .header("User-Agent", "Pelagic/1.0")
            .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
            .build();
        return send(client, request, uri, maxBytes);
    }

    private static String send(HttpClient client, HttpRequest request, URI uri, int maxBytes) {
        try {
            HttpResponse<InputStream> response =
                client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                byte[] bytes = body.readNBytes(maxBytes + 1);
                if (bytes.length > maxBytes) {
                    throw new BoardFetchException("Board response from " + uri.getHost()
                        + " was larger than " + maxBytes + " bytes.");
                }
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    throw new BoardFetchException("Board returned HTTP " + response.statusCode()
                        + " for " + uri + ".");
                }
                return new String(bytes, StandardCharsets.UTF_8);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BoardFetchException("Reading " + uri + " was interrupted.", e);
        } catch (IOException e) {
            throw new BoardFetchException("Could not read " + uri + ": " + e.getMessage(), e);
        }
    }
}
