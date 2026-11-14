package com.jobagentic.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.service.sourcing.AdzunaClient;
import com.jobagentic.service.sourcing.ArbeitnowClient;
import com.jobagentic.service.sourcing.Board;
import com.jobagentic.service.sourcing.BoardFetchException;
import com.jobagentic.service.sourcing.CareerjetClient;
import com.jobagentic.service.sourcing.JoobleClient;
import com.jobagentic.service.sourcing.RawJob;
import com.jobagentic.service.sourcing.RemoteOkClient;
import com.jobagentic.service.sourcing.RemotiveClient;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The public feeds and the keyed search adapters.
 *
 * <p>The fixtures keep the parts that make each provider awkward: Remote OK's
 * leading legal entry, Remotive's nested object, Arbeitnow's seconds-based
 * timestamp, Adzuna's nested company and location, Careerjet's missing id, and
 * Jooble's POST body. A client that cannot survive those is not ready to put
 * postings in front of a person.
 */
class AggregatorClientTest {

    private static final String REMOTEOK = """
        [
          {"legal": "This is a legal notice, not a posting."},
          {
            "id": "rok-1",
            "slug": "senior-ml-engineer",
            "company": "Acme",
            "position": "Senior ML Engineer",
            "tags": ["python", "full-time", "machine-learning"],
            "description": "<p>Build <strong>ranking</strong> systems.</p>",
            "location": "Worldwide",
            "url": "https://remoteok.com/remote-jobs/rok-1",
            "date": "2026-11-10T12:00:00Z"
          }
        ]
        """;

    private static final String REMOTIVE = """
        {
          "job-count": 1,
          "jobs": [
            {
              "id": 42,
              "title": "Data Engineer",
              "company_name": "Northstar",
              "candidate_required_location": "Europe",
              "url": "https://remotive.com/remote-jobs/data/42",
              "description": "<p>Own the warehouse.</p>",
              "category": "Data",
              "job_type": "full_time",
              "salary": "€60,000 - €80,000 per year",
              "publication_date": "2026-11-09T08:30:00Z"
            }
          ]
        }
        """;

    private static final String ARBEITNOW = """
        {
          "data": [
            {
              "slug": "staff-engineer-berlin",
              "title": "Staff Engineer",
              "company_name": "Current",
              "location": "Berlin",
              "url": "https://www.arbeitnow.com/view/staff-engineer-berlin",
              "description": "<p>Lead the platform team.</p>",
              "tags": ["engineering"],
              "job_types": ["full_time"],
              "remote": false,
              "created_at": 1794312000
            }
          ]
        }
        """;

    private static final String ADZUNA = """
        {
          "results": [
            {
              "id": "adz-1",
              "title": "Backend Engineer",
              "company": {"display_name": "Atlas"},
              "location": {"display_name": "Remote"},
              "description": "<p>Build APIs with Java.</p>",
              "redirect_url": "https://www.adzuna.co.uk/jobs/details/adz-1",
              "created": "2026-11-08T10:00:00Z",
              "contract_time": "full_time",
              "category": {"label": "IT Jobs"},
              "salary_min": 65000,
              "salary_max": 85000,
              "salary_is_predicted": "0"
            },
            {
              "id": "adz-2",
              "title": "Platform Engineer",
              "company": {"display_name": "Atlas"},
              "location": {"display_name": "London"},
              "description": "<p>Own the platform.</p>",
              "redirect_url": "https://www.adzuna.co.uk/jobs/details/adz-2",
              "created": "2026-11-07T10:00:00Z",
              "contract_time": "full_time",
              "category": {"label": "IT Jobs"},
              "salary_min": 90000,
              "salary_max": 110000,
              "salary_is_predicted": "1"
            }
          ]
        }
        """;

    private static final String CAREERJET = """
        {
          "type": "JOBS",
          "hits": 1,
          "jobs": [
            {
              "title": "Platform Engineer",
              "company": "Orbit",
              "locations": "London",
              "description": "Run Kubernetes and Terraform.",
              "url": "https://www.careerjet.co.uk/jobad/abc123",
              "date": "2026-11-07",
              "type": "full_time",
              "salary": "GBP 55,000 - 70,000 per year",
              "salary_currency_code": "GBP",
              "salary_min": 55000,
              "salary_max": 70000,
              "salary_type": "Y"
            }
          ]
        }
        """;

    private static final String CAREERJET_LOCATIONS = """
        {
          "type": "LOCATIONS",
          "message": "multiple locations found",
          "locations": ["London, UK", "London, Canada"],
          "response_time": 0.1
        }
        """;

    private static final String JOOBLE = """
        {
          "totalCount": 1,
          "jobs": [
            {
              "id": "joob-1",
              "title": "Site Reliability Engineer",
              "location": "Remote",
              "snippet": "Keep the platform reliable with Kubernetes.",
              "type": "Full-time",
              "link": "https://example.com/jobs/joob-1",
              "company": "Pulse",
              "salary": "£50,000 - £60,000 per year",
              "updated": "2026-11-06T09:00:00Z"
            }
          ]
        }
        """;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private HttpServer server;
    private String baseUrl;
    private volatile String careerjetAuthorization;
    private volatile String careerjetReferer;
    private volatile String careerjetQuery;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String body;
            int status = 200;

            if (path.equals("/api/remote-jobs")) {
                body = REMOTIVE;
            } else if (path.equals("/api/job-board-api")) {
                body = ARBEITNOW;
            } else if (path.equals("/api")) {
                body = REMOTEOK;
            } else if (path.startsWith("/v1/api/jobs/")) {
                body = ADZUNA;
            } else if (path.equals("/v4/query")) {
                careerjetAuthorization = exchange.getRequestHeaders().getFirst("Authorization");
                careerjetReferer = exchange.getRequestHeaders().getFirst("Referer");
                careerjetQuery = exchange.getRequestURI().getRawQuery();
                body = careerjetQuery != null && careerjetQuery.contains("location=Nowhere")
                    ? CAREERJET_LOCATIONS
                    : CAREERJET;
            } else if (path.equals("/test-key")) {
                body = JOOBLE;
            } else {
                status = 404;
                body = "{\"error\":\"not found\"}";
            }

            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void remoteOkSkipsTheLegalEntryAndMapsTheFeed() {
        RemoteOkClient client = new RemoteOkClient(objectMapper, baseUrl);
        List<RawJob> jobs = client.fetch(new Board("remoteok", "all", "Remote OK"));

        assertEquals(1, jobs.size(), "the legal notice is not a posting");
        RawJob job = jobs.get(0);
        assertEquals("rok-1", job.externalId());
        assertEquals("Senior ML Engineer", job.title());
        assertEquals("Acme", job.company());
        assertEquals("Worldwide", job.location());
        assertEquals("python", job.department());
        assertEquals("Full-time", job.employmentType());
        assertEquals(Boolean.TRUE, job.remote());
        assertEquals(LocalDateTime.parse("2026-11-10T12:00"), job.postedAt());
        assertEquals("Build ranking systems.", job.description());
    }

    @Test
    void remotiveMapsTheNestedFeedAndTheRemoteFlag() {
        RemotiveClient client = new RemotiveClient(objectMapper, baseUrl);
        List<RawJob> jobs = client.fetch(new Board("remotive", "all", "Remotive"));

        assertEquals(1, jobs.size());
        RawJob job = jobs.get(0);
        assertEquals("42", job.externalId());
        assertEquals("Data Engineer", job.title());
        assertEquals("Northstar", job.company());
        assertEquals("Europe", job.location());
        assertEquals("Data", job.department());
        assertEquals("Full-time", job.employmentType());
        assertEquals(Boolean.TRUE, job.remote());
        assertEquals(LocalDateTime.parse("2026-11-09T08:30"), job.postedAt());
        assertEquals("Own the warehouse.", job.description());
        assertEquals("€60,000 - €80,000 per year", job.salaryText());
        assertEquals(new BigDecimal("60000.00"), job.salaryMin());
        assertEquals(new BigDecimal("80000.00"), job.salaryMax());
        assertEquals("EUR", job.salaryCurrency());
        assertEquals("YEAR", job.salaryPeriod());
    }

    @Test
    void arbeitnowReadsTheSecondsTimestampAndTheExplicitRemoteFlag() {
        ArbeitnowClient client = new ArbeitnowClient(objectMapper, baseUrl);
        List<RawJob> jobs = client.fetch(new Board("arbeitnow", "all", "Arbeitnow"));

        assertEquals(1, jobs.size());
        RawJob job = jobs.get(0);
        assertEquals("staff-engineer-berlin", job.externalId());
        assertEquals("Staff Engineer", job.title());
        assertEquals("Current", job.company());
        assertEquals("Berlin", job.location());
        assertEquals("engineering", job.department());
        assertEquals("Full-time", job.employmentType());
        assertEquals(Boolean.FALSE, job.remote());
        assertEquals(LocalDateTime.parse("2026-11-10T12:00"), job.postedAt());
        assertEquals("Lead the platform team.", job.description());
    }

    @Test
    void adzunaMapsTheSavedSearchResult() {
        AdzunaClient client = new AdzunaClient(objectMapper, baseUrl, "app-id", "app-key", "", "");
        List<RawJob> jobs = client.fetch(new Board("adzuna", "gb:software-engineer:london", "Adzuna"));

        assertEquals(2, jobs.size());
        RawJob job = jobs.get(0);
        assertEquals("adz-1", job.externalId());
        assertEquals("Backend Engineer", job.title());
        assertEquals("Atlas", job.company());
        assertEquals("Remote", job.location());
        assertEquals("IT Jobs", job.department());
        assertEquals("Full-time", job.employmentType());
        assertEquals(Boolean.TRUE, job.remote());
        assertEquals(LocalDateTime.parse("2026-11-08T10:00"), job.postedAt());
        assertEquals("Build APIs with Java.", job.description());
        assertEquals(new BigDecimal("65000.00"), job.salaryMin());
        assertEquals(new BigDecimal("85000.00"), job.salaryMax());
        assertEquals("GBP", job.salaryCurrency());
        assertEquals("YEAR", job.salaryPeriod());

        RawJob predicted = jobs.get(1);
        assertEquals("adz-2", predicted.externalId());
        assertNull(predicted.salaryMin(), "a modelled salary is not an advertised fact");
        assertNull(predicted.salaryMax());
        assertNull(predicted.salaryPeriod());
    }

    @Test
    void careerjetUsesAStableIdWhenTheProviderHasNone() {
        CareerjetClient client = careerjetClient("test-key");
        List<RawJob> jobs = client.fetch(new Board(
            "careerjet", "en_GB:software-engineer:london", "Careerjet"));

        assertEquals(1, jobs.size());
        RawJob job = jobs.get(0);
        assertEquals(64, job.externalId().length(), "a SHA-256 keeps the id bounded");
        assertEquals("Platform Engineer", job.title());
        assertEquals("Orbit", job.company());
        assertEquals("London", job.location());
        assertEquals("Full-time", job.employmentType());
        assertNull(job.remote(), "a London posting is not guessed to be remote");
        assertEquals(LocalDateTime.parse("2026-11-07T00:00"), job.postedAt());
        assertEquals("Run Kubernetes and Terraform.", job.description());
        assertEquals("GBP 55,000 - 70,000 per year", job.salaryText());
        assertEquals(new BigDecimal("55000.00"), job.salaryMin());
        assertEquals(new BigDecimal("70000.00"), job.salaryMax());
        assertEquals("GBP", job.salaryCurrency());
        assertEquals("YEAR", job.salaryPeriod());
    }

    @Test
    void careerjetUsesV4BasicAuthAndTheRegisteredReferer() {
        CareerjetClient client = careerjetClient("test-key");
        client.fetch(new Board("careerjet", "en_GB:software-engineer:london", "Careerjet"));

        String expected = "Basic " + Base64.getEncoder()
            .encodeToString("test-key:".getBytes(StandardCharsets.UTF_8));
        assertEquals(expected, careerjetAuthorization);
        assertEquals("https://example.com/jobs", careerjetReferer);
        assertTrue(careerjetQuery.contains("locale_code=en_GB"));
        assertTrue(careerjetQuery.contains("user_ip=203.0.113.7"));
        assertTrue(careerjetQuery.contains("user_agent=Pelagic%2F1.0"));
        assertTrue(careerjetQuery.contains("location=london"));
    }

    @Test
    void careerjetExplainsAnUnresolvedLocationInsteadOfReturningAnEmptyBoard() {
        CareerjetClient client = careerjetClient("test-key");
        BoardFetchException failure = assertThrows(BoardFetchException.class,
            () -> client.fetch(new Board(
                "careerjet", "en_GB:software-engineer:Nowhere", "Careerjet")));

        assertTrue(failure.getMessage().contains("could not resolve the location"));
        assertTrue(failure.getMessage().contains("multiple locations found"));
    }

    private CareerjetClient careerjetClient(String apiKey) {
        return new CareerjetClient(
            objectMapper,
            baseUrl,
            apiKey,
            "203.0.113.7",
            "Pelagic/1.0",
            "https://example.com/jobs",
            "en_GB",
            "",
            "");
    }

    @Test
    void jooblePostsTheSearchAndMapsTheSnippet() {
        JoobleClient client = new JoobleClient(objectMapper, baseUrl, "test-key", "");
        List<RawJob> jobs = client.fetch(new Board(
            "jooble", "software-engineer:london", "Jooble"));

        assertEquals(1, jobs.size());
        RawJob job = jobs.get(0);
        assertEquals("joob-1", job.externalId());
        assertEquals("Site Reliability Engineer", job.title());
        assertEquals("Pulse", job.company());
        assertEquals("Remote", job.location());
        assertEquals("Full-time", job.employmentType());
        assertEquals(Boolean.TRUE, job.remote());
        assertEquals(LocalDateTime.parse("2026-11-06T09:00"), job.postedAt());
        assertEquals("Keep the platform reliable with Kubernetes.", job.description());
        assertEquals("£50,000 - £60,000 per year", job.salaryText());
        assertEquals(new BigDecimal("50000.00"), job.salaryMin());
        assertEquals(new BigDecimal("60000.00"), job.salaryMax());
        assertEquals("GBP", job.salaryCurrency());
        assertEquals("YEAR", job.salaryPeriod());
    }

    @Test
    void aKeyedProviderWithoutItsKeyFailsBeforeAnyRequest() {
        assertThrows(BoardFetchException.class,
            () -> new AdzunaClient(objectMapper, baseUrl, "", "", "", "")
                .fetch(new Board("adzuna", "gb", "Adzuna")));
        assertThrows(BoardFetchException.class,
            () -> new JoobleClient(objectMapper, baseUrl, "", "")
                .fetch(new Board("jooble", "software-engineer", "Jooble")));
        assertThrows(BoardFetchException.class,
            () -> new CareerjetClient(objectMapper, baseUrl, "", "203.0.113.7",
                "Pelagic/1.0", "https://example.com/jobs", "en_GB", "", "")
                .fetch(new Board("careerjet", "en_GB", "Careerjet")));
        assertThrows(BoardFetchException.class,
            () -> new CareerjetClient(objectMapper, baseUrl, "test-key", "",
                "Pelagic/1.0", "https://example.com/jobs", "en_GB", "", "")
                .fetch(new Board("careerjet", "en_GB", "Careerjet")));
        assertThrows(BoardFetchException.class,
            () -> new CareerjetClient(objectMapper, baseUrl, "test-key", "203.0.113.7",
                "Pelagic/1.0", "", "en_GB", "", "")
                .fetch(new Board("careerjet", "en_GB", "Careerjet")));
    }

    @Test
    void anHttpErrorIsABoardFailureRatherThanAnEmptyBoard() {
        RemoteOkClient client = new RemoteOkClient(objectMapper, baseUrl + "/missing");
        BoardFetchException failure = assertThrows(BoardFetchException.class,
            () -> client.fetch(new Board("remoteok", "all", "Remote OK")));
        assertTrue(failure.getMessage().contains("HTTP 404"));
        assertNotNull(failure.getMessage());
    }
}
