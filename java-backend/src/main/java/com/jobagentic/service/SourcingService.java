package com.jobagentic.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.dto.EvaluationRequest;
import com.jobagentic.dto.ResumeResponse;
import com.jobagentic.dto.SaveSourcedJobResponse;
import com.jobagentic.dto.SaveTrackedJobRequest;
import com.jobagentic.dto.SourcedJobDetailResponse;
import com.jobagentic.dto.SourcedJobPageResponse;
import com.jobagentic.dto.SourcedJobSummaryResponse;
import com.jobagentic.dto.SourcingMatchRequest;
import com.jobagentic.dto.SourcingMatchResponse;
import com.jobagentic.dto.SourcingRefreshResponse;
import com.jobagentic.dto.SourcingStatusResponse;
import com.jobagentic.exception.ConflictException;
import com.jobagentic.model.EvaluationReport;
import com.jobagentic.model.JobPosting;
import com.jobagentic.model.SourcedJob;
import com.jobagentic.model.SourcedJobMatch;
import com.jobagentic.model.SourcedJobReport;
import com.jobagentic.model.TrackedJob;
import com.jobagentic.repository.SourcedJobMatchRepository;
import com.jobagentic.repository.SourcedJobReportRepository;
import com.jobagentic.repository.SourcedJobRepository;
import com.jobagentic.repository.TrackedJobRepository;
import com.jobagentic.service.sourcing.Board;
import com.jobagentic.service.sourcing.BoardClient;
import com.jobagentic.service.sourcing.RoleFamily;
import com.jobagentic.service.sourcing.RawJob;
import com.jobagentic.service.sourcing.SourcingFields;
import com.jobagentic.util.Timestamps;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The sourcing feed: read public boards, remember what was found, and score a
 * bounded batch of new postings against the account's own resume.
 *
 * <p>Three rules shape this service.
 *
 * <p><b>It reads, never applies.</b> The provider APIs are public posting
 * feeds. Nothing here signs in to an employer, stores a job-board password, or
 * submits a form. Applying stays the browser's job, where the customer's own
 * session and a human are available.
 *
 * <p><b>A decision is remembered.</b> Matching is bounded per run, and the
 * decision table is what stops the next run from spending its budget on the
 * same weak leads. A skipped posting is not hidden; it is explained.
 *
 * <p><b>The tracker is only touched with a score.</b> Saving a sourced posting
 * scores it against the current resume first, and a match run only saves roles
 * that clear the same threshold the automation engine uses. Nothing enters the
 * pipeline as an unlabelled number.
 */
@Service
public class SourcingService {

    private static final Logger logger = LoggerFactory.getLogger(SourcingService.class);

    private static final List<String> PROVIDER_NAMES = List.of(
        "ashby", "greenhouse", "lever",
        "remoteok", "remotive", "arbeitnow",
        "adzuna", "jooble", "careerjet");
    private static final Set<String> PROVIDERS = Set.copyOf(PROVIDER_NAMES);

    /**
     * Search APIs rather than whole boards. Their tokens may contain colons so
     * a configured entry can carry a query and a place.
     */
    private static final Set<String> QUERY_PROVIDERS = Set.of("adzuna", "jooble", "careerjet");

    private static final Map<String, String> FEED_LABELS = Map.of(
        "remoteok", "Remote OK",
        "remotive", "Remotive",
        "arbeitnow", "Arbeitnow"
    );

    private static final java.util.regex.Pattern SIMPLE_TOKEN =
        java.util.regex.Pattern.compile("[A-Za-z0-9_-]{1,100}");
    private static final java.util.regex.Pattern QUERY_TOKEN =
        java.util.regex.Pattern.compile("[A-Za-z0-9_.:-]{1,200}");

    private static final Map<String, String> DISPLAY_NAMES = Map.ofEntries(
        Map.entry("airbnb", "Airbnb"),
        Map.entry("anthropic", "Anthropic"),
        Map.entry("brex", "Brex"),
        Map.entry("coinbase", "Coinbase"),
        Map.entry("datadog", "Datadog"),
        Map.entry("figma", "Figma"),
        Map.entry("gitlab", "GitLab"),
        Map.entry("instacart", "Instacart"),
        Map.entry("linear", "Linear"),
        Map.entry("notion", "Notion"),
        Map.entry("openai", "OpenAI"),
        Map.entry("plaid", "Plaid"),
        Map.entry("posthog", "PostHog"),
        Map.entry("ramp", "Ramp"),
        Map.entry("shopify", "Shopify"),
        Map.entry("spotify", "Spotify"),
        Map.entry("stripe", "Stripe"),
        Map.entry("vercel", "Vercel")
    );

    private static final String SAVED = "SAVED";
    private static final String SKIPPED = "SKIPPED";
    private static final String SOURCE = "SOURCED";
    private static final int DEFAULT_MATCH_LIMIT = 50;
    private static final int MAX_MATCH_LIMIT = 100;
    private static final int DEFAULT_MIN_OVERALL = 70;
    private static final int MAX_PAGE_SIZE = 100;

    private final SourcedJobRepository sourcedJobs;
    private final SourcedJobMatchRepository matches;
    private final SourcedJobReportRepository reports;
    private final TrackedJobRepository trackedJobs;
    private final TrackedJobService trackedJobService;
    private final ResumeService resumes;
    private final EvaluationService evaluations;
    private final ObjectMapper objectMapper;
    private final Map<String, BoardClient> clients;
    private final TransactionTemplate transactions;
    private final ReentrantLock refreshLock = new ReentrantLock();

    @Value("${app.sourcing.enabled:true}")
    private boolean enabled;

    @Value("${app.sourcing.scheduler-enabled:true}")
    private boolean schedulerEnabled;

    @Value("${app.sourcing.boards:}")
    private String boardsConfig;

    @Value("${app.sourcing.max-per-board:250}")
    private int maxPerBoard;

    @Value("${app.sourcing.max-description-chars:60000}")
    private int maxDescriptionChars;

    @Value("${app.sourcing.min-refresh-interval-ms:300000}")
    private long minRefreshIntervalMs;

    private List<Board> boards = List.of();
    private volatile LocalDateTime lastRefreshStartedAt;
    private volatile SourcingRefreshResponse lastRefresh;

    public SourcingService(SourcedJobRepository sourcedJobs,
                           SourcedJobMatchRepository matches,
                           SourcedJobReportRepository reports,
                           TrackedJobRepository trackedJobs,
                           TrackedJobService trackedJobService,
                           ResumeService resumes,
                           EvaluationService evaluations,
                           ObjectMapper objectMapper,
                           List<BoardClient> clients,
                           PlatformTransactionManager transactionManager) {
        this.sourcedJobs = sourcedJobs;
        this.matches = matches;
        this.reports = reports;
        this.trackedJobs = trackedJobs;
        this.trackedJobService = trackedJobService;
        this.resumes = resumes;
        this.evaluations = evaluations;
        this.objectMapper = objectMapper;
        this.clients = clients.stream()
            .collect(java.util.stream.Collectors.toUnmodifiableMap(BoardClient::provider, client -> client));
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @PostConstruct
    void init() {
        this.boards = parseBoards(boardsConfig);
        if (!enabled) {
            logger.info("Job sourcing is disabled.");
        } else if (boards.isEmpty()) {
            logger.warn("Job sourcing is enabled but no boards are configured. Set SOURCING_BOARDS to provider:token pairs.");
        } else {
            logger.info("Job sourcing is watching {} board(s): {}", boards.size(),
                boards.stream().map(Board::label).toList());
        }
    }

    /**
     * Reads every configured board, then updates the shared feed one board at a
     * time. Each board is its own transaction: a provider that starts returning
     * nonsense cannot roll back the postings the others just supplied.
     *
     * <p>Manual and scheduled refreshes share the same lock and the same
     * cooldown. The cooldown is not a rate limit on reads; it is what stops a
     * person (or a retry loop) from hammering six third-party APIs because a
     * page has not changed yet.
     */
    public SourcingRefreshResponse refresh() {
        if (!enabled) {
            throw new ConflictException("Job sourcing is disabled.");
        }
        if (boards.isEmpty()) {
            throw new ConflictException("No sourcing boards are configured.");
        }
        if (!refreshLock.tryLock()) {
            throw new ConflictException("A sourcing refresh is already running.");
        }

        LocalDateTime started = Timestamps.now();
        try {
            enforceCooldown(started);
            lastRefreshStartedAt = started;

            int attempted = 0;
            int succeeded = 0;
            int seen = 0;
            int created = 0;
            int updated = 0;
            int deactivated = 0;
            List<String> errors = new ArrayList<>();
            // Saved searches can overlap: a Jooble software-engineer search and a
            // data-engineer search both return the same posting. Remembering
            // every posting seen in this run lets a board update what an earlier
            // board inserted, and stops the earlier board from deactivating a
            // posting that another search still returns.
            Set<String> seenThisRefresh = new HashSet<>();

            for (Board board : boards) {
                attempted++;
                BoardClient client = clients.get(board.provider());
                if (client == null) {
                    errors.add(board.label() + ": no client is registered for this provider.");
                    continue;
                }
                try {
                    List<RawJob> raw = client.fetch(board);
                    IngestOutcome outcome = applyBoard(board, raw, seenThisRefresh);
                    succeeded++;
                    seen += outcome.seen();
                    created += outcome.created();
                    updated += outcome.updated();
                    deactivated += outcome.deactivated();
                    if (outcome.truncated()) {
                        logger.warn("Sourcing board {} returned {} postings; kept the {} newest.",
                            board.label(), outcome.seen(), outcome.stored());
                    }
                } catch (Exception e) {
                    errors.add(board.label() + ": " + message(e));
                    logger.warn("Sourcing board {} failed: {}", board.label(), e.toString());
                }
            }

            LocalDateTime finished = Timestamps.now();
            SourcingRefreshResponse report = SourcingRefreshResponse.builder()
                .startedAt(started.toString())
                .finishedAt(finished.toString())
                .boardsAttempted(attempted)
                .boardsSucceeded(succeeded)
                .jobsSeen(seen)
                .jobsCreated(created)
                .jobsUpdated(updated)
                .jobsDeactivated(deactivated)
                .activeJobs(sourcedJobs.countByActiveTrue())
                .durationMs(Duration.between(started, finished).toMillis())
                .errors(List.copyOf(errors))
                .build();

            lastRefresh = report;
            logger.info("Sourcing refresh: {} of {} board(s) succeeded; {} created, {} updated, {} deactivated, {} error(s).",
                succeeded, attempted, created, updated, deactivated, errors.size());
            return report;
        } finally {
            refreshLock.unlock();
        }
    }

    /**
     * Applies one board's postings to the feed. Package-private so the
     * deduplication and deactivation rules can be tested without a live
     * provider.
     */
    IngestOutcome applyBoard(Board board, List<RawJob> raw) {
        return applyBoard(board, raw, new HashSet<>());
    }

    /**
     * Applies one board's postings, treating postings another saved search
     * already returned in this same refresh as seen.
     *
     * <p>A posting's identity is {@code provider + externalId}, which is what
     * the unique index enforces. Two saved searches for the same provider can
     * legitimately return the same posting, so the second search must update the
     * row the first inserted instead of inserting it again and failing the whole
     * board. Ownership stays with the board that first stored the row, and
     * {@code seenByOtherBoards} stops that board from deactivating a posting
     * another search still returns.
     */
    IngestOutcome applyBoard(Board board, List<RawJob> raw, Set<String> seenByOtherBoards) {
        List<RawJob> capped = cap(raw);
        boolean truncated = capped.size() < raw.size();

        return transactions.execute(status -> {
            Map<String, SourcedJob> owned = new HashMap<>();
            for (SourcedJob row : sourcedJobs.findByProviderAndBoard(board.provider(), board.token())) {
                owned.put(row.getExternalId(), row);
            }
            Map<String, SourcedJob> resolved = new HashMap<>(owned);

            LocalDateTime now = Timestamps.now();
            Set<String> seen = new HashSet<>();
            int created = 0;
            int updated = 0;

            for (RawJob item : capped) {
                String externalId = SourcingFields.trimToNull(item.externalId());
                String title = SourcingFields.trimToNull(item.title());
                String jobUrl = SourcingFields.trimToNull(item.url());
                String description = SourcingFields.trimToNull(item.description());
                if (externalId == null || title == null || jobUrl == null || description == null) {
                    continue;
                }
                if (!seen.add(externalId)) {
                    continue;
                }

                SourcedJob row = resolved.get(externalId);
                if (row == null) {
                    // Another saved search for this provider may already own the
                    // posting. Update it rather than inserting a duplicate that
                    // the unique index would reject.
                    row = sourcedJobs.findByProviderAndExternalId(board.provider(), externalId).orElse(null);
                    if (row != null) {
                        resolved.put(externalId, row);
                    }
                }
                if (row == null) {
                    row = SourcedJob.builder()
                        .provider(board.provider())
                        .board(board.token())
                        .externalId(externalId)
                        .firstSeenAt(now)
                        .build();
                    resolved.put(externalId, row);
                    created++;
                } else {
                    updated++;
                }

                row.setCompany(limit(SourcingFields.firstNonBlank(item.company(), board.company()), 255));
                row.setTitle(limit(title, 255));
                row.setJobUrl(limit(jobUrl, 1024));
                row.setCanonicalUrl(canonicalUrl(jobUrl));
                row.setDescription(limit(description, Math.max(1, maxDescriptionChars)));
                if (item.location() != null) {
                    row.setLocation(limit(item.location(), 255));
                }
                if (item.department() != null) {
                    row.setDepartment(limit(item.department(), 255));
                }
                if (item.employmentType() != null) {
                    row.setEmploymentType(limit(item.employmentType(), 64));
                }
                if (item.remote() != null) {
                    row.setRemote(item.remote());
                }
                if (item.postedAt() != null) {
                    row.setPostedAt(item.postedAt());
                }
                // Salary is a fact from the latest read, so a board that stops
                // publishing pay clears it rather than leaving a stale range.
                row.setSalaryText(limit(item.salaryText(), 255));
                row.setSalaryMin(item.salaryMin());
                row.setSalaryMax(item.salaryMax());
                row.setSalaryCurrency(limit(item.salaryCurrency(), 3));
                row.setSalaryPeriod(limit(item.salaryPeriod(), 16));
                row.setSalaryAnnualMin(annualize(item.salaryMin(), item.salaryPeriod()));
                row.setSalaryAnnualMax(annualize(item.salaryMax(), item.salaryPeriod()));
                row.setLastSeenAt(now);
                row.setActive(true);
                sourcedJobs.save(row);
                seenByOtherBoards.add(refreshKey(board.provider(), externalId));
            }

            int deactivated = 0;
            if (!truncated) {
                for (SourcedJob row : owned.values()) {
                    if (row.isActive()
                            && !seen.contains(row.getExternalId())
                            && !seenByOtherBoards.contains(refreshKey(board.provider(), row.getExternalId()))) {
                        row.setActive(false);
                        sourcedJobs.save(row);
                        deactivated++;
                    }
                }
            }

            return new IngestOutcome(raw.size(), capped.size(), truncated, created, updated, deactivated);
        });
    }

    /** One posting's identity across every saved search for a provider. */
    private static String refreshKey(String provider, String externalId) {
        return provider + "\u0000" + externalId;
    }

    @Transactional(readOnly = true)
    public SourcedJobPageResponse list(Long userId,
                                       String query,
                                       String provider,
                                       String location,
                                       String workMode,
                                       Integer postedWithinDays,
                                       BigDecimal minSalary,
                                       String salaryCurrency,
                                       boolean salaryOnly,
                                       int page,
                                       int limit) {
        return readSince(userId, query, provider, location, workMode,
            postedSince(postedWithinDays), minSalary, salaryCurrency, salaryOnly, page, limit);
    }

    /**
     * The same feed read, bounded by an explicit moment instead of "the last N
     * days". The saved-search digest uses this so "new since the last email"
     * stays exact even when a scheduler run is late or skipped; the public feed
     * keeps its day-based filter.
     */
    SourcedJobPageResponse readSince(Long userId,
                                     String query,
                                     String provider,
                                     String location,
                                     String workMode,
                                     LocalDateTime since,
                                     BigDecimal minSalary,
                                     String salaryCurrency,
                                     boolean salaryOnly,
                                     int page,
                                     int limit) {
        int size = clamp(limit, 1, MAX_PAGE_SIZE);
        int pageNumber = Math.max(page, 0);
        String providerFilter = normalizeProvider(provider);
        String needle = normalizeQuery(query);
        String locationFilter = normalizeLocation(location);
        String workModeFilter = normalizeWorkMode(workMode);
        String currencyFilter = normalizeSalaryCurrency(salaryCurrency, minSalary);
        BigDecimal salaryFloor = normalizeSalaryFloor(minSalary);

        List<SourcedJob> rows = sourcedJobs.search(
            userId, providerFilter, needle, locationFilter, workModeFilter, since,
            salaryOnly, salaryFloor, currencyFilter,
            PageRequest.of(pageNumber, size));
        long total = sourcedJobs.countSearch(
            userId, providerFilter, needle, locationFilter, workModeFilter, since,
            salaryOnly, salaryFloor, currencyFilter);
        Map<Long, SourcedJobMatch> decisions = decisionsFor(userId, rows);
        Map<String, Long> trackedByUrl = trackedByUrl(userId, rows);

        List<SourcedJobSummaryResponse> items = rows.stream()
            .map(job -> summary(job, decisions.get(job.getId()), trackedId(job, decisions.get(job.getId()), trackedByUrl)))
            .toList();

        return SourcedJobPageResponse.builder()
            .items(items)
            .page(pageNumber)
            .limit(size)
            .total(total)
            .hasMore((long) (pageNumber + 1) * size < total)
            .build();
    }

    @Transactional(readOnly = true)
    public Optional<SourcedJobDetailResponse> find(Long userId, Long id) {
        SourcedJob job = sourcedJobs.findById(id).orElse(null);
        if (job == null) {
            return Optional.empty();
        }
        SourcedJobMatch match = matches.findByUserIdAndSourcedJobId(userId, id).orElse(null);
        Map<String, Long> trackedByUrl = trackedByUrl(userId, List.of(job));
        boolean reported = reports.existsBySourcedJobIdAndUserId(id, userId);
        return Optional.of(detail(job, match, trackedId(job, match, trackedByUrl), reported));
    }

    /**
     * Hides one posting from this account's feed because the person says it has
     * closed.
     *
     * <p>The report is account-scoped. One person following a stale link is not
     * evidence that a role is gone for everyone; the board's own refresh stays
     * the authority, and a posting that leaves its board is deactivated by that
     * refresh rather than by a report. What the report does is stop a dead link
     * from wasting the reporter's time and scoring budget.
     *
     * <p>Returns false when the posting does not exist, so the route can answer
     * 404 rather than silently accepting an id that names nothing.
     */
    @Transactional
    public boolean reportExpired(Long userId, Long sourcedJobId) {
        if (!sourcedJobs.existsById(sourcedJobId)) {
            return false;
        }
        if (!reports.existsBySourcedJobIdAndUserId(sourcedJobId, userId)) {
            reports.save(SourcedJobReport.builder()
                .sourcedJobId(sourcedJobId)
                .userId(userId)
                .reason("EXPIRED")
                .build());
        }
        return true;
    }

    /** Undoes a report, so a mistaken click does not hide a live role for good. */
    @Transactional
    public boolean clearExpiredReport(Long userId, Long sourcedJobId) {
        if (!sourcedJobs.existsById(sourcedJobId)) {
            return false;
        }
        reports.deleteBySourcedJobIdAndUserId(sourcedJobId, userId);
        return true;
    }

    /**
     * Scores one posting against the account's current resume and saves it to
     * the tracker. The source is SOURCED, not PASTED, so the person can see
     * where the role came from.
     */
    @Transactional
    public Optional<SaveSourcedJobResponse> save(Long userId, Long sourcedJobId) {
        SourcedJob job = sourcedJobs.findById(sourcedJobId).orElse(null);
        if (job == null) {
            return Optional.empty();
        }
        if (!job.isActive()) {
            throw new ConflictException("This posting is no longer listed by its board.");
        }

        ResumeResponse resume = resumes.current(userId).orElseThrow(() ->
            new ConflictException("Save a resume to your account before saving a sourced role."));

        EvaluationReport report = evaluate(job, resume);
        TrackedJobService.Saved saved = trackedJobService.save(userId, requestFor(job, resume, report));
        upsertMatch(userId, job, SAVED, report.getOverall(), null, saved.job().getId());

        return Optional.of(SaveSourcedJobResponse.builder()
            .sourcedJobId(job.getId())
            .created(saved.created())
            .job(saved.job())
            .build());
    }

    /**
     * Scores up to {@code limit} postings this account has never decided about.
     *
     * <p>Each posting is its own transaction. A tracker that is full, or a
     * posting whose text turns out to be unusable, is recorded in the report
     * and does not roll back the roles already saved beside it. The same
     * division the automation sweep uses applies here.
     */
    public SourcingMatchResponse match(Long userId, SourcingMatchRequest request) {
        int limit = clamp(request == null || request.getLimit() == null
            ? DEFAULT_MATCH_LIMIT : request.getLimit(), 1, MAX_MATCH_LIMIT);
        int threshold = clamp(request == null || request.getMinOverall() == null
            ? DEFAULT_MIN_OVERALL : request.getMinOverall(), 0, 100);
        boolean rescoreSkipped = request != null && Boolean.TRUE.equals(request.getRescoreSkipped());

        ResumeResponse resume = resumes.current(userId).orElseThrow(() ->
            new ConflictException("Save a resume to your account before matching sourced roles."));

        if (rescoreSkipped) {
            transactions.executeWithoutResult(status ->
                matches.deleteByUserIdAndStatus(userId, SKIPPED));
        }

        List<SourcedJob> candidates = sourcedJobs.findUnmatched(userId, PageRequest.of(0, limit));
        int considered = 0;
        int saved = 0;
        int skipped = 0;
        int failed = 0;
        List<String> messages = new ArrayList<>();

        for (SourcedJob job : candidates) {
            considered++;
            try {
                MatchOutcome outcome = transactions.execute(status ->
                    matchOne(userId, job, resume, threshold));
                if (outcome == MatchOutcome.SAVED) {
                    saved++;
                } else {
                    skipped++;
                }
            } catch (Exception e) {
                failed++;
                if (messages.size() < 10) {
                    messages.add(job.getTitle() + " at " + job.getCompany() + ": " + message(e));
                }
                logger.warn("Sourcing match failed for sourced job {}: {}", job.getId(), e.toString());
                if (e.getMessage() != null && e.getMessage().contains("already tracking")) {
                    // Every later save would fail the same way. Stop rather than
                    // logging the same refusal fifty times.
                    break;
                }
            }
        }

        return SourcingMatchResponse.builder()
            .considered(considered)
            .saved(saved)
            .skipped(skipped)
            .failed(failed)
            .minOverall(threshold)
            .resumeName(resume.getName())
            .remainingUnmatched(sourcedJobs.countUnmatched(userId))
            .finishedAt(Timestamps.now().toString())
            .messages(List.copyOf(messages))
            .build();
    }

    @Transactional(readOnly = true)
    public SourcingStatusResponse status(Long userId) {
        return SourcingStatusResponse.builder()
            .enabled(enabled)
            .schedulerEnabled(schedulerEnabled)
            .refreshing(refreshLock.isLocked())
            .boards(boards.stream().map(Board::label).toList())
            .activeJobs(sourcedJobs.countByActiveTrue())
            .savedMatches(matches.countByUserIdAndStatus(userId, SAVED))
            .skippedMatches(matches.countByUserIdAndStatus(userId, SKIPPED))
            .remainingUnmatched(sourcedJobs.countUnmatched(userId))
            .hasResume(resumes.hasAny(userId))
            .lastRefresh(lastRefresh)
            .build();
    }

    private void enforceCooldown(LocalDateTime now) {
        if (minRefreshIntervalMs <= 0 || lastRefreshStartedAt == null) {
            return;
        }
        long elapsed = Duration.between(lastRefreshStartedAt, now).toMillis();
        if (elapsed >= 0 && elapsed < minRefreshIntervalMs) {
            long seconds = Math.max(1, (minRefreshIntervalMs - elapsed) / 1000);
            throw new ConflictException(
                "Sourcing was refreshed recently. Try again in about " + seconds + " second(s).");
        }
    }

    private List<RawJob> cap(List<RawJob> raw) {
        if (maxPerBoard <= 0 || raw.size() <= maxPerBoard) {
            return raw;
        }
        Comparator<RawJob> newestFirst = Comparator.comparing(
            RawJob::postedAt, Comparator.nullsLast(Comparator.reverseOrder()));
        return raw.stream().sorted(newestFirst).limit(maxPerBoard).toList();
    }

    private MatchOutcome matchOne(Long userId, SourcedJob job, ResumeResponse resume, int threshold) {
        EvaluationReport report = evaluate(job, resume);
        if (report.getOverall() < threshold) {
            upsertMatch(userId, job, SKIPPED, report.getOverall(),
                "Scored " + report.getOverall() + ", below the " + threshold + " threshold.", null);
            return MatchOutcome.SKIPPED;
        }

        // The score is lexical, and shared vocabulary can lift an adjacent
        // title over the line. Keep the score, but do not put a role in the
        // tracker when the title and every title-like line in the resume are
        // confidently in different families. The reason is visible, and a
        // manual save can still override it.
        String titleMismatch = RoleFamily.mismatch(resume.getContent(), job.getTitle());
        if (titleMismatch != null) {
            upsertMatch(userId, job, SKIPPED, report.getOverall(),
                "Scored " + report.getOverall() + ", but the title reads as " + titleMismatch
                    + " and the resume's titles do not; not saved.", null);
            return MatchOutcome.SKIPPED;
        }

        TrackedJobService.Saved saved = trackedJobService.save(userId, requestFor(job, resume, report));
        upsertMatch(userId, job, SAVED, report.getOverall(), null, saved.job().getId());
        return MatchOutcome.SAVED;
    }

    private EvaluationReport evaluate(SourcedJob job, ResumeResponse resume) {
        JobPosting posting = JobPosting.builder()
            .id(limit(job.getProvider() + ":" + job.getExternalId(), 255))
            .company(job.getCompany())
            .title(job.getTitle())
            .location(job.getLocation())
            .type(job.getEmploymentType())
            .domain(job.getDepartment())
            .posted(job.getPostedAt() == null ? null : job.getPostedAt().toLocalDate().toString())
            .description(job.getDescription())
            .build();

        return evaluations.evaluateResume(EvaluationRequest.builder()
            .resumeText(resume.getContent())
            .resumeName(resume.getName() == null ? "resume" : resume.getName())
            .job(posting)
            .build());
    }

    private SaveTrackedJobRequest requestFor(SourcedJob job, ResumeResponse resume, EvaluationReport report) {
        return SaveTrackedJobRequest.builder()
            .jobTitle(job.getTitle())
            .company(job.getCompany())
            .location(job.getLocation())
            .jobUrl(job.getJobUrl())
            .jobDescription(job.getDescription())
            .source(SOURCE)
            .resumeName(resume.getName())
            .report(objectMapper.valueToTree(report))
            .build();
    }

    private void upsertMatch(Long userId, SourcedJob job, String status,
                             Integer overall, String reason, Long trackedJobId) {
        SourcedJobMatch row = matches.findByUserIdAndSourcedJobId(userId, job.getId())
            .orElseGet(() -> SourcedJobMatch.builder()
                .userId(userId)
                .sourcedJobId(job.getId())
                .build());
        row.setStatus(status);
        row.setOverall(overall);
        row.setReason(limit(reason, 500));
        row.setTrackedJobId(trackedJobId);
        matches.save(row);
    }

    private Map<Long, SourcedJobMatch> decisionsFor(Long userId, List<SourcedJob> rows) {
        if (rows.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = rows.stream().map(SourcedJob::getId).toList();
        Map<Long, SourcedJobMatch> result = new HashMap<>();
        for (SourcedJobMatch match : matches.findByUserIdAndSourcedJobIdIn(userId, ids)) {
            result.put(match.getSourcedJobId(), match);
        }
        return result;
    }

    private Map<String, Long> trackedByUrl(Long userId, List<SourcedJob> rows) {
        List<String> urls = rows.stream()
            .map(SourcedJob::getJobUrl)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        if (urls.isEmpty()) {
            return Map.of();
        }
        Map<String, Long> result = new HashMap<>();
        for (TrackedJob row : trackedJobs.findByUserIdAndJobUrlIn(userId, urls)) {
            result.putIfAbsent(row.getJobUrl(), row.getId());
        }
        return result;
    }

    private static Long trackedId(SourcedJob job, SourcedJobMatch match, Map<String, Long> trackedByUrl) {
        if (match != null && match.getTrackedJobId() != null) {
            return match.getTrackedJobId();
        }
        return trackedByUrl.get(job.getJobUrl());
    }

    private static SourcedJobSummaryResponse summary(SourcedJob job, SourcedJobMatch match, Long trackedJobId) {
        return SourcedJobSummaryResponse.builder()
            .id(job.getId())
            .provider(job.getProvider())
            .board(job.getBoard())
            .company(job.getCompany())
            .title(job.getTitle())
            .location(job.getLocation())
            .jobUrl(job.getJobUrl())
            .department(job.getDepartment())
            .employmentType(job.getEmploymentType())
            .remote(job.getRemote())
            .workMode(workMode(job))
            .salaryText(job.getSalaryText())
            .salaryMin(job.getSalaryMin())
            .salaryMax(job.getSalaryMax())
            .salaryCurrency(job.getSalaryCurrency())
            .salaryPeriod(job.getSalaryPeriod())
            .salaryAnnualMin(job.getSalaryAnnualMin())
            .salaryAnnualMax(job.getSalaryAnnualMax())
            .postedAt(iso(job.getPostedAt()))
            .firstSeenAt(iso(job.getFirstSeenAt()))
            .lastSeenAt(iso(job.getLastSeenAt()))
            .saved(trackedJobId != null)
            .trackedJobId(trackedJobId)
            .matchStatus(match == null ? null : match.getStatus())
            .matchScore(match == null ? null : match.getOverall())
            .build();
    }

    private static SourcedJobDetailResponse detail(SourcedJob job,
                                                   SourcedJobMatch match,
                                                   Long trackedJobId,
                                                   boolean reportedExpired) {
        return SourcedJobDetailResponse.builder()
            .job(summary(job, match, trackedJobId))
            .description(job.getDescription())
            .matchReason(match == null ? null : match.getReason())
            .active(job.isActive())
            .reportedExpired(reportedExpired)
            .build();
    }

    static List<Board> parseBoards(String config) {
        if (config == null || config.isBlank()) {
            return List.of();
        }

        List<Board> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String entry : config.split(",")) {
            String value = entry.trim();
            if (value.isEmpty()) {
                continue;
            }
            int colon = value.indexOf(':');
            if (colon <= 0 || colon == value.length() - 1) {
                throw new IllegalStateException(
                    "Sourcing board \"" + value + "\" must be written provider:token.");
            }
            String provider = value.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String token = value.substring(colon + 1).trim();
            if (!PROVIDERS.contains(provider)) {
                throw new IllegalStateException("Sourcing board \"" + value
                    + "\" names an unknown provider. Expected one of: "
                    + String.join(", ", PROVIDER_NAMES) + ".");
            }
            java.util.regex.Pattern allowed =
                QUERY_PROVIDERS.contains(provider) ? QUERY_TOKEN : SIMPLE_TOKEN;
            if (!allowed.matcher(token).matches()) {
                throw new IllegalStateException(
                    "Sourcing board \"" + value + "\" has an invalid token.");
            }
            if (!seen.add(provider + ":" + token.toLowerCase(Locale.ROOT))) {
                continue;
            }
            result.add(new Board(provider, token, boardCompany(provider, token)));
        }
        return List.copyOf(result);
    }

    static String normalizeProvider(String provider) {
        String value = SourcingFields.trimToNull(provider);
        if (value == null) {
            return null;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        if (!PROVIDERS.contains(lower)) {
            throw new IllegalArgumentException("Unknown sourcing provider \"" + value
                + "\". Expected one of: " + String.join(", ", PROVIDER_NAMES) + ".");
        }
        return lower;
    }

    static String normalizeQuery(String query) {
        String value = SourcingFields.trimToNull(query);
        if (value == null) {
            return null;
        }
        if (value.length() > 200) {
            value = value.substring(0, 200);
        }
        return "%" + value.toLowerCase(Locale.ROOT) + "%";
    }

    static String normalizeLocation(String location) {
        String value = SourcingFields.trimToNull(location);
        if (value == null) {
            return null;
        }
        if (value.length() > 120) {
            value = value.substring(0, 120);
        }
        return "%" + value.toLowerCase(Locale.ROOT) + "%";
    }

    static String normalizeWorkMode(String workMode) {
        String value = SourcingFields.trimToNull(workMode);
        if (value == null) {
            return null;
        }
        String upper = value.toUpperCase(Locale.ROOT);
        if (!upper.equals("REMOTE") && !upper.equals("HYBRID") && !upper.equals("ONSITE")) {
            throw new IllegalArgumentException("Unknown work mode \"" + value
                + "\". Expected REMOTE, HYBRID or ONSITE.");
        }
        return upper;
    }

    /**
     * A salary filter must name its currency. Comparing a GBP figure with a EUR
     * one would silently invent an exchange rate, which this product does not
     * do, so a floor without a currency is a client error rather than a guess.
     */
    static String normalizeSalaryCurrency(String currency, BigDecimal minSalary) {
        String value = SourcingFields.trimToNull(currency);
        if (value == null) {
            if (minSalary != null && minSalary.signum() > 0) {
                throw new IllegalArgumentException(
                    "Choose a currency for the minimum salary filter; Pelagic does not convert pay "
                        + "between currencies.");
            }
            return null;
        }
        String upper = value.toUpperCase(Locale.ROOT);
        if (!upper.matches("[A-Z]{3}")) {
            throw new IllegalArgumentException("Unknown salary currency \"" + value
                + "\". Use a three-letter ISO code such as GBP or EUR.");
        }
        return upper;
    }

    static BigDecimal normalizeSalaryFloor(BigDecimal minSalary) {
        if (minSalary == null || minSalary.signum() <= 0) {
            return null;
        }
        if (minSalary.compareTo(new BigDecimal("100000000")) > 0) {
            throw new IllegalArgumentException("Minimum salary is too large.");
        }
        return minSalary.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * The stated amount as a yearly figure, for comparison only. The factors
     * are the conventional full-time year, not a claim about a particular
     * contract: 12 months, 52 weeks, 260 days or 2,080 hours.
     */
    private static BigDecimal annualize(BigDecimal amount, String period) {
        if (amount == null || period == null) {
            return null;
        }
        BigDecimal multiplier = switch (period) {
            case "YEAR" -> BigDecimal.ONE;
            case "MONTH" -> BigDecimal.valueOf(12);
            case "WEEK" -> BigDecimal.valueOf(52);
            case "DAY" -> BigDecimal.valueOf(260);
            case "HOUR" -> BigDecimal.valueOf(2080);
            default -> null;
        };
        if (multiplier == null) {
            return null;
        }
        return amount.multiply(multiplier).setScale(2, RoundingMode.HALF_UP);
    }

    private static LocalDateTime postedSince(Integer postedWithinDays) {
        if (postedWithinDays == null || postedWithinDays <= 0) {
            return null;
        }
        int days = clamp(postedWithinDays, 1, 365);
        return LocalDateTime.now().minusDays(days);
    }

    private static String workMode(SourcedJob job) {
        if (Boolean.TRUE.equals(job.getRemote())) {
            return "REMOTE";
        }
        String location = job.getLocation();
        if (location != null && location.toLowerCase(Locale.ROOT).contains("hybrid")) {
            return "HYBRID";
        }
        if (Boolean.FALSE.equals(job.getRemote())) {
            return "ONSITE";
        }
        return null;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /**
     * A conservative identity for a posting's URL: the fragment and known
     * tracking parameters are removed, the host is lowercased, and trailing
     * slashes are dropped.
     *
     * <p>The whole query string is deliberately kept otherwise. Some boards put
     * the posting id in a parameter — Stripe's Greenhouse URLs are all
     * {@code https://stripe.com/jobs/search?gh_jid=...} — so dropping every
     * parameter would merge hundreds of different roles into one. A
     * company-and-title match is not used either, because two openings with the
     * same title at one employer are often different roles in different cities.
     */
    static String canonicalUrl(String rawUrl) {
        String value = SourcingFields.trimToNull(rawUrl);
        if (value == null) {
            return null;
        }
        int hash = value.indexOf('#');
        if (hash >= 0) {
            value = value.substring(0, hash);
        }
        String query = null;
        int question = value.indexOf('?');
        if (question >= 0) {
            query = value.substring(question + 1);
            value = value.substring(0, question);
        }
        value = value.replaceFirst("(?i)^https?://", "");
        int slash = value.indexOf('/');
        String host = (slash < 0 ? value : value.substring(0, slash)).toLowerCase(Locale.ROOT);
        String path = slash < 0 ? "" : value.substring(slash);
        if (host.startsWith("www.")) {
            host = host.substring(4);
        }
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        if (host.isEmpty()) {
            return null;
        }
        String params = filterTrackingParams(query);
        return params.isEmpty() ? host + path : host + path + "?" + params;
    }

    /**
     * Drops the parameters that only describe how someone arrived at a posting,
     * and sorts what remains so two orders of the same parameters compare equal.
     * Everything else is identity and stays.
     */
    private static String filterTrackingParams(String query) {
        if (query == null || query.isBlank()) {
            return "";
        }
        List<String> kept = new ArrayList<>();
        for (String pair : query.split("&")) {
            String trimmed = pair.trim();
            if (!trimmed.isEmpty() && !isTrackingParam(trimmed)) {
                kept.add(trimmed);
            }
        }
        kept.sort(String::compareTo);
        return String.join("&", kept);
    }

    private static boolean isTrackingParam(String pair) {
        int equals = pair.indexOf('=');
        String key = (equals < 0 ? pair : pair.substring(0, equals)).toLowerCase(Locale.ROOT);
        return key.startsWith("utm_")
            || key.equals("ref")
            || key.equals("referrer")
            || key.equals("referer")
            || key.equals("source")
            || key.equals("src")
            || key.equals("campaign")
            || key.equals("medium")
            || key.equals("fbclid")
            || key.equals("gclid")
            || key.equals("mc_cid")
            || key.equals("mc_eid")
            || key.equals("lever-source")
            || key.equals("lever-origin")
            || key.equals("gh_src");
    }

    private static String limit(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static String boardCompany(String provider, String token) {
        String display = DISPLAY_NAMES.get(token.toLowerCase(Locale.ROOT));
        if (display != null) {
            return display;
        }
        String feed = FEED_LABELS.get(provider);
        if (feed != null) {
            return feed;
        }
        return titleCase(token);
    }

    private static String titleCase(String token) {
        String[] parts = token.replace('-', ' ').replace('_', ' ')
            .replace(':', ' ').replace('.', ' ').split("\\s+");
        StringBuilder result = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (!result.isEmpty()) {
                result.append(' ');
            }
            result.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return result.toString();
    }

    private static String message(Throwable error) {
        String value = error.getMessage();
        if (value == null || value.isBlank()) {
            return error.getClass().getSimpleName();
        }
        return limit(value, 500);
    }

    private static String iso(LocalDateTime value) {
        return value == null ? null : value.toString();
    }

    private enum MatchOutcome {
        SAVED,
        SKIPPED
    }

    record IngestOutcome(int seen, int stored, boolean truncated,
                         int created, int updated, int deactivated) {
    }
}

