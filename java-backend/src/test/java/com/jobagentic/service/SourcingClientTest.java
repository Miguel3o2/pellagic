package com.jobagentic.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.service.sourcing.AshbyClient;
import com.jobagentic.service.sourcing.Board;
import com.jobagentic.service.sourcing.BoardFetchException;
import com.jobagentic.service.sourcing.GreenhouseClient;
import com.jobagentic.service.sourcing.LeverClient;
import com.jobagentic.service.sourcing.RawJob;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The three public board readers.
 *
 * <p>The fixtures are deliberately the shapes the providers actually return:
 * Greenhouse's double-escaped HTML, Lever's epoch date and plain description,
 * Ashby's unlisted entries. A client that cannot survive those is not ready to
 * put postings in front of a person.
 */
class SourcingClientTest {

    private static final String GREENHOUSE = """
        {
          "jobs": [
            {
              "id": 101,
              "title": "Staff ML Engineer",
              "company_name": "Acme",
              "absolute_url": "https://example.com/acme/101",
              "location": {"name": "Remote"},
              "content": "&lt;p&gt;Build &lt;strong&gt;ranking&lt;/strong&gt; systems.&lt;/p&gt;",
              "first_published": "2026-10-01T09:00:00-04:00",
              "departments": [{"name": "Engineering"}]
            },
            {
              "id": 102,
              "title": "No description",
              "company_name": "Acme",
              "absolute_url": "https://example.com/acme/102",
              "location": {"name": "NYC"},
              "content": "",
              "first_published": "2026-10-01T09:00:00-04:00"
            }
          ]
        }
        """;

    private static final String LEVER = """
        [
          {
            "id": "lev-1",
            "text": "ML Engineer",
            "hostedUrl": "https://jobs.lever.co/acme/lev-1",
            "descriptionPlain": "Own ranking. Python and SQL.",
            "categories": {
              "location": "Remote",
              "department": "Engineering",
              "commitment": "Full-time"
            },
            "createdAt": 1791566108174,
            "workplaceType": "remote",
            "salaryRange": {
              "min": 120000,
              "max": 160000,
              "currency": "USD",
              "interval": "per-year-salary"
            },
            "salaryDescriptionPlain": "The base range is $120,000 - $160,000 per year."
          }
        ]
        """;

    private static final String ASHBY = """
        {
          "jobs": [
            {
              "id": "ash-1",
              "title": "Research Engineer",
              "jobUrl": "https://jobs.ashbyhq.com/acme/ash-1",
              "descriptionPlain": "Work on LLM and retrieval.",
              "location": "Europe",
              "department": "Research",
              "team": "ML",
              "employmentType": "FullTime",
              "isListed": true,
              "isRemote": true,
              "workplaceType": "Remote",
              "publishedAt": "2026-03-12T16:38:15.322+00:00",
              "compensation": {
                "compensationTierSummary": "$150K - $200K Offers Equity",
                "scrapeableCompensationSalarySummary": "$150K - $200K",
                "summaryComponents": [
                  {
                    "compensationType": "Salary",
                    "interval": "1 YEAR",
                    "currencyCode": "USD",
                    "minValue": 150000,
                    "maxValue": 200000
                  },
                  {
                    "compensationType": "EquityPercentage",
                    "interval": "NONE",
                    "currencyCode": null,
                    "minValue": null,
                    "maxValue": null
                  }
                ]
              }
            },
            {
              "id": "ash-2",
              "title": "Secret",
              "jobUrl": "https://jobs.ashbyhq.com/acme/ash-2",
              "descriptionPlain": "Hidden.",
              "isListed": false
            }
          ]
        }
        """;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private HttpServer server;
    private String baseUrl;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String body;
            int status = 200;

            if (path.startsWith("/v1/boards/acme/jobs")) {
                body = GREENHOUSE;
            } else if (path.startsWith("/v0/postings/acme")) {
                body = LEVER;
            } else if (path.startsWith("/posting-api/job-board/acme")) {
                body = ASHBY;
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
    void greenhouseStripsEscapedHtmlAndConvertsTheOffsetDate() {
        GreenhouseClient client = new GreenhouseClient(objectMapper, baseUrl);
        List<RawJob> jobs = client.fetch(new Board("greenhouse", "acme", "Acme"));

        assertEquals(1, jobs.size(), "a posting without a description is not usable and is skipped");
        RawJob job = jobs.get(0);
        assertEquals("101", job.externalId());
        assertEquals("Staff ML Engineer", job.title());
        assertEquals("Acme", job.company());
        assertEquals("Remote", job.location());
        assertEquals("Engineering", job.department());
        assertEquals(java.time.LocalDateTime.parse("2026-10-01T13:00"), job.postedAt());
        assertEquals("Build ranking systems.", job.description());
        assertTrue(!job.description().contains("<"));
    }

    @Test
    void leverUsesThePlainDescriptionAndTheEpochTimestamp() {
        LeverClient client = new LeverClient(objectMapper, baseUrl);
        List<RawJob> jobs = client.fetch(new Board("lever", "acme", "Acme"));

        assertEquals(1, jobs.size());
        RawJob job = jobs.get(0);
        assertEquals("lev-1", job.externalId());
        assertEquals("ML Engineer", job.title());
        assertEquals("Remote", job.location());
        assertEquals("Engineering", job.department());
        assertEquals("Full-time", job.employmentType());
        assertEquals(Boolean.TRUE, job.remote());
        assertNotNull(job.postedAt());
        assertEquals("Own ranking. Python and SQL.", job.description());
        assertEquals(new BigDecimal("120000.00"), job.salaryMin());
        assertEquals(new BigDecimal("160000.00"), job.salaryMax());
        assertEquals("USD", job.salaryCurrency());
        assertEquals("YEAR", job.salaryPeriod());
        assertEquals("The base range is $120,000 - $160,000 per year.", job.salaryText());
    }

    @Test
    void ashbySkipsUnlistedEntriesAndNormalisesTheEmploymentType() {
        AshbyClient client = new AshbyClient(objectMapper, baseUrl);
        List<RawJob> jobs = client.fetch(new Board("ashby", "acme", "Acme"));

        assertEquals(1, jobs.size(), "an unlisted posting is not part of the public board");
        RawJob job = jobs.get(0);
        assertEquals("ash-1", job.externalId());
        assertEquals("Research Engineer", job.title());
        assertEquals("Europe", job.location());
        assertEquals("Research", job.department());
        assertEquals("Full-time", job.employmentType());
        assertEquals(Boolean.TRUE, job.remote());
        assertEquals("2026-03-12T16:38:15.322", job.postedAt().toString());
        assertEquals(new BigDecimal("150000.00"), job.salaryMin());
        assertEquals(new BigDecimal("200000.00"), job.salaryMax());
        assertEquals("USD", job.salaryCurrency());
        assertEquals("YEAR", job.salaryPeriod());
        assertEquals("$150K - $200K", job.salaryText());
    }

    @Test
    void anHttpErrorIsABoardFailureRatherThanAnEmptyBoard() {
        LeverClient client = new LeverClient(objectMapper, baseUrl);
        BoardFetchException failure = assertThrows(BoardFetchException.class,
            () -> client.fetch(new Board("lever", "missing", "Missing")));
        assertTrue(failure.getMessage().contains("HTTP 404"));
    }
}
