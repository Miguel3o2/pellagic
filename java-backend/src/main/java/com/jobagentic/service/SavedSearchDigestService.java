package com.jobagentic.service;

import com.jobagentic.dto.SourcedJobPageResponse;
import com.jobagentic.dto.SourcedJobSummaryResponse;
import com.jobagentic.model.SavedSearch;
import com.jobagentic.model.User;
import com.jobagentic.repository.SavedSearchRepository;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.service.sourcing.SourcingFields;
import com.jobagentic.util.Timestamps;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The daily "new roles for your saved searches" email.
 *
 * <p>One email per account, not one per search: a person with five searches
 * should not get five messages, and grouping also means a mail failure is one
 * retry rather than five. A search is only included when it has at least one
 * new posting, and its {@code lastDigestAt} only moves when the message was
 * actually delivered. A skipped or failed send therefore retries the same
 * window next run instead of losing it.
 *
 * <p>"New" means posted since the last delivered email for that search. A
 * posting the feed discovered late but that was published before the window is
 * not emailed again; the feed still shows it, and this keeps the email from
 * replaying old roles.
 */
@Service
public class SavedSearchDigestService {

    private static final Logger logger = LoggerFactory.getLogger(SavedSearchDigestService.class);

    /** A digest is a prompt, not the feed; the rest stays one click away. */
    static final int JOBS_PER_SEARCH = 5;

    private final SavedSearchRepository savedSearches;
    private final UserRepository users;
    private final SourcingService sourcingService;
    private final OneTimeCodeService mail;
    private final String frontendUrl;

    public SavedSearchDigestService(SavedSearchRepository savedSearches,
                                    UserRepository users,
                                    SourcingService sourcingService,
                                    OneTimeCodeService mail,
                                    @Value("${app.frontend-url}") String frontendUrl) {
        this.savedSearches = savedSearches;
        this.users = users;
        this.sourcingService = sourcingService;
        this.mail = mail;
        this.frontendUrl = frontendUrl == null ? "" : frontendUrl.replaceAll("/+$", "");
    }

    /** One run over every enabled search, grouped by account. */
    @Transactional
    public DigestRunResult sendDue() {
        List<SavedSearch> enabled =
            savedSearches.findByDigestEnabledTrueOrderByUserIdAscCreatedAtAsc();
        Map<Long, List<SavedSearch>> byUser = new LinkedHashMap<>();
        for (SavedSearch search : enabled) {
            byUser.computeIfAbsent(search.getUserId(), key -> new ArrayList<>()).add(search);
        }

        int usersEmailed = 0;
        int searchesIncluded = 0;
        int jobsIncluded = 0;
        int usersSkipped = 0;
        int usersFailed = 0;

        for (Map.Entry<Long, List<SavedSearch>> entry : byUser.entrySet()) {
            User user = users.findById(entry.getKey()).orElse(null);
            if (user == null || !user.isEmailVerified()) {
                // An unverified address is not a delivery channel. The search
                // stays; once the address is confirmed the next run picks it up.
                usersSkipped++;
                continue;
            }
            List<DigestSection> sections = collect(user.getId(), entry.getValue());
            if (sections.isEmpty()) {
                continue;
            }
            boolean delivered;
            try {
                delivered = mail.deliverNoticeReported(
                    user.getEmail(), subject(sections), body(user, sections));
            } catch (RuntimeException e) {
                delivered = false;
                logger.warn("Saved-search digest to one account threw; it will be retried next run ({})",
                    e.getMessage());
            }
            if (!delivered) {
                // The mail channel reports failure instead of throwing, so this is
                // the only place that knows the message never left. The searches'
                // clocks stay where they were and the next run retries the window.
                usersFailed++;
                continue;
            }

            LocalDateTime sentAt = Timestamps.now();
            for (DigestSection section : sections) {
                section.search().setLastDigestAt(sentAt);
            }
            savedSearches.saveAll(sections.stream().map(DigestSection::search).toList());
            usersEmailed++;
            searchesIncluded += sections.size();
            jobsIncluded += sections.stream().mapToInt(section -> section.items().size()).sum();
        }

        logger.info("Saved-search digest: {} email(s), {} search(es), {} job(s); "
                + "{} account(s) skipped, {} failed.",
            usersEmailed, searchesIncluded, jobsIncluded, usersSkipped, usersFailed);
        return new DigestRunResult(usersEmailed, searchesIncluded, jobsIncluded,
            usersSkipped, usersFailed);
    }

    /**
     * The searches that have something new, with the postings to show. Package
     * private so the selection can be tested without sending mail.
     */
    List<DigestSection> collect(Long userId, List<SavedSearch> searches) {
        List<DigestSection> sections = new ArrayList<>();
        for (SavedSearch search : searches) {
            LocalDateTime since = search.getLastDigestAt() != null
                ? search.getLastDigestAt()
                : search.getCreatedAt();
            try {
                SourcedJobPageResponse page = sourcingService.readSince(
                    userId,
                    search.getQuery(),
                    search.getProvider(),
                    search.getLocation(),
                    search.getWorkMode(),
                    since,
                    search.getMinSalary(),
                    search.getSalaryCurrency(),
                    search.isSalaryOnly(),
                    0,
                    JOBS_PER_SEARCH);
                if (!page.getItems().isEmpty()) {
                    sections.add(new DigestSection(search, page.getItems(), page.getTotal()));
                }
            } catch (IllegalArgumentException e) {
                // A stored filter the feed would now reject (for example a
                // currency removed from the allow-list) must not stop the other
                // searches. It is logged once per run rather than emailed.
                logger.warn("Saved search {} has a filter the feed rejected: {}",
                    search.getId(), e.getMessage());
            }
        }
        return sections;
    }

    private static String subject(List<DigestSection> sections) {
        return sections.size() == 1
            ? "New roles for \"" + sections.get(0).search().getName() + "\""
            : "New roles for your saved searches";
    }

    private String body(User user, List<DigestSection> sections) {
        StringBuilder text = new StringBuilder();
        String name = SourcingFields.trimToNull(user.getName());
        text.append("Hi ").append(name == null ? "there" : name).append(",\n\n");
        text.append("Here are the roles posted since the last email that match your saved searches.\n");

        for (DigestSection section : sections) {
            text.append('\n').append(section.search().getName()).append(" — ")
                .append(section.total()).append(" new\n");
            for (SourcedJobSummaryResponse job : section.items()) {
                text.append("  - ").append(job.getTitle()).append(" at ").append(job.getCompany()).append('\n');
                text.append("    ").append(job.getLocation() == null
                    ? "Location not listed" : job.getLocation());
                text.append(" · ").append(pay(job)).append('\n');
                text.append("    ").append(job.getJobUrl()).append('\n');
            }
            if (section.total() > section.items().size()) {
                text.append("  ...and ").append(section.total() - section.items().size())
                    .append(" more.\n");
            }
        }

        text.append("\nSee every match: ").append(frontendUrl).append("/jobs\n");
        text.append("\nThese emails are sent because you saved a search. Turn one off:\n");
        for (DigestSection section : sections) {
            text.append("  - \"").append(section.search().getName()).append("\": ")
                .append(frontendUrl).append("/digest/unsubscribe?token=")
                .append(section.search().getDigestToken()).append('\n');
        }
        text.append("\nYour saved searches and their filters stay in your account.\n");
        return text.toString();
    }

    /** The pay sentence the feed shows, or an explicit absence. */
    private static String pay(SourcedJobSummaryResponse job) {
        String currency = job.getSalaryCurrency() == null ? "" : job.getSalaryCurrency() + " ";
        if (job.getSalaryMin() != null || job.getSalaryMax() != null) {
            String low = amount(job.getSalaryMin());
            String high = amount(job.getSalaryMax());
            String range;
            if (low == null) {
                range = "up to " + high;
            } else if (high == null || low.equals(high)) {
                range = low;
            } else {
                range = low + " - " + high;
            }
            return currency + range + period(job.getSalaryPeriod());
        }
        String text = SourcingFields.trimToNull(job.getSalaryText());
        return text == null ? "pay not stated" : text;
    }

    private static String amount(java.math.BigDecimal value) {
        return value == null ? null : new java.text.DecimalFormat("#,##0.##").format(value);
    }

    private static String period(String period) {
        if (period == null) {
            return "";
        }
        return switch (period) {
            case "YEAR" -> " a year";
            case "MONTH" -> " a month";
            case "WEEK" -> " a week";
            case "DAY" -> " a day";
            case "HOUR" -> " an hour";
            default -> "";
        };
    }

    /** One search's contribution to an email. */
    record DigestSection(SavedSearch search,
                         List<SourcedJobSummaryResponse> items,
                         long total) {
    }

    /** What one run did, for the scheduler log and the tests. */
    public record DigestRunResult(int usersEmailed,
                                  int searchesIncluded,
                                  int jobsIncluded,
                                  int usersSkipped,
                                  int usersFailed) {
    }
}
