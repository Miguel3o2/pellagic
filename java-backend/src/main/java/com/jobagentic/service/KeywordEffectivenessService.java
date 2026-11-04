package com.jobagentic.service;

import com.jobagentic.model.EditorTier;
import com.jobagentic.model.KeywordObservation;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Measures whether a keyword is associated with a better report before any
 * model is allowed to act on it.
 *
 * <p>The unit is one de-identified keyword observation: a term, whether the
 * resume matched it, and the report's overall score. For each term the service
 * compares the mean score when the term is matched with the mean score when it
 * is missing. A term is {@code effective} only when there are enough samples,
 * enough observations in both groups, and a positive lift above the configured
 * threshold. Correlation is not causation, so the label means "the evidence is
 * strong enough to use", not "adding this term guarantees a better score".
 *
 * <p>The snapshot is cached briefly because the AI edit endpoint asks about
 * several terms per request. The controller refreshes it after a consented
 * submission, so a new observation is visible immediately.
 */
@Service
public class KeywordEffectivenessService {

    private static final long CACHE_TTL_MS = 30_000;

    private final ResumeCorpusStore corpusStore;
    private final int minSamples;
    private final int minGroup;
    private final double minLift;

    private volatile Snapshot cache;
    private volatile long cacheAt;

    public KeywordEffectivenessService(
            ResumeCorpusStore corpusStore,
            @Value("${app.training.effectiveness.min-samples:20}") int minSamples,
            @Value("${app.training.effectiveness.min-group:5}") int minGroup,
            @Value("${app.training.effectiveness.min-lift:3.0}") double minLift) {
        this.corpusStore = corpusStore;
        this.minSamples = Math.max(1, minSamples);
        this.minGroup = Math.max(1, minGroup);
        this.minLift = Math.max(0.0, minLift);
    }

    public int minSamples() {
        return minSamples;
    }

    public int minGroup() {
        return minGroup;
    }

    public double minLift() {
        return minLift;
    }

    /** Drops the cached snapshot; the next read recomputes it. */
    public void refresh() {
        cache = null;
    }

    public Snapshot snapshot() {
        Snapshot current = cache;
        long now = System.currentTimeMillis();
        if (current != null && now - cacheAt < CACHE_TTL_MS) {
            return current;
        }
        synchronized (this) {
            if (cache == null || now - cacheAt >= CACHE_TTL_MS) {
                cache = compute();
                cacheAt = now;
            }
            return cache;
        }
    }

    /**
     * True only when this exact term has passed the evidence thresholds. The
     * comparison is case-insensitive because the posting and the ontology do
     * not always agree on casing.
     */
    public boolean isEffective(String term) {
        if (term == null || term.isBlank()) {
            return false;
        }
        String wanted = term.trim();
        return snapshot().keywords().stream()
            .anyMatch(keyword -> keyword.effective()
                && keyword.term().equalsIgnoreCase(wanted));
    }

    /**
     * The three-tier answer for one term. {@code implicitSupport} is the report's
     * {@code PARTIAL} status: a family cousin is present, so an edit can be
     * grounded in existing work. A term with no adjacent evidence is omitted
     * even when the corpus knows about it, because the editor has nothing in the
     * resume to attach it to.
     *
     * <p>The cold-start branch is the important one: fewer than {@code minSamples}
     * observations is not proof that a term is ineffective. It is simply not
     * enough evidence, so the term becomes an unvalidated suggestion instead of
     * being locked out.
     */
    public Confidence confidence(String term, boolean implicitSupport) {
        String wanted = term == null ? "" : term.trim();
        KeywordEvidence evidence = wanted.isEmpty() ? null : snapshot().keywords().stream()
            .filter(keyword -> keyword.term().equalsIgnoreCase(wanted))
            .findFirst()
            .orElse(null);

        int samples = evidence == null ? 0 : evidence.samples();
        int matched = evidence == null ? 0 : evidence.matched();
        int missing = evidence == null ? 0 : evidence.missing();
        double lift = evidence == null ? 0.0 : evidence.lift();
        Double observedLift = samples == 0 ? null : lift;

        if (!implicitSupport) {
            return new Confidence(
                EditorTier.OMITTED, samples, observedLift, matched, missing,
                minSamples, minGroup, minLift,
                "The resume has no adjacent evidence for this term, so the editor will not suggest it."
            );
        }

        if (evidence != null && evidence.effective()) {
            return new Confidence(
                EditorTier.VERIFIED, samples, observedLift, matched, missing,
                minSamples, minGroup, minLift,
                "The evidence gate passed: " + samples + " samples, " + matched + " matched, "
                    + missing + " missing, lift +" + lift + "."
            );
        }

        if (samples < minSamples) {
            String reason = samples == 0
                ? "No consented samples yet. Offered as an unvalidated suggestion; it does not change the match score."
                : "Only " + samples + " of " + minSamples
                    + " samples. Offered as an unvalidated suggestion; it does not change the match score.";
            return new Confidence(
                EditorTier.SUGGESTED, samples, observedLift, matched, missing,
                minSamples, minGroup, minLift, reason
            );
        }

        String reason = evidence == null
            ? "No measured evidence for this term."
            : evidence.reason();
        return new Confidence(
            EditorTier.OMITTED, samples, observedLift, matched, missing,
            minSamples, minGroup, minLift,
            reason + " The editor will not suggest it."
        );
    }

    private Snapshot compute() {
        List<KeywordObservation> observations = corpusStore.readKeywordObservations();
        Map<String, Map<String, KeywordObservation>> grouped = new LinkedHashMap<>();
        Map<String, Map<String, KeywordObservation>> outcomeGrouped = new LinkedHashMap<>();
        Map<String, String> displayTerms = new HashMap<>();
        Map<String, String> families = new HashMap<>();
        Set<String> sampleIds = new HashSet<>();
        Set<String> outcomeSampleIds = new HashSet<>();

        for (KeywordObservation observation : observations) {
            if (observation == null || observation.term() == null || observation.term().isBlank()) {
                continue;
            }
            String key = observation.term().trim().toLowerCase(Locale.ROOT);
            String sampleId = observation.sampleId();
            if (sampleId == null || sampleId.isBlank()) {
                continue;
            }
            boolean isOutcome = observation.outcome() != null && !observation.outcome().isBlank();
            if (isOutcome) {
                outcomeSampleIds.add(sampleId);
                outcomeGrouped.computeIfAbsent(key, ignored -> new LinkedHashMap<>())
                    .putIfAbsent(sampleId, observation);
            } else {
                sampleIds.add(sampleId);
                grouped.computeIfAbsent(key, ignored -> new LinkedHashMap<>())
                    .putIfAbsent(sampleId, observation);
            }
            displayTerms.putIfAbsent(key, observation.term().trim());
            if (observation.family() != null && !observation.family().isBlank()) {
                families.putIfAbsent(key, observation.family());
            }
        }

        List<KeywordEvidence> keywords = new ArrayList<>();
        for (Map.Entry<String, Map<String, KeywordObservation>> entry : grouped.entrySet()) {
            String key = entry.getKey();
            List<KeywordObservation> rows = new ArrayList<>(entry.getValue().values());
            int samples = rows.size();
            int matched = 0;
            int partial = 0;
            int missing = 0;
            List<Integer> matchedScores = new ArrayList<>();
            List<Integer> missingScores = new ArrayList<>();

            for (KeywordObservation row : rows) {
                String status = row.status() == null ? "" : row.status().trim().toLowerCase(Locale.ROOT);
                switch (status) {
                    case "matched" -> {
                        matched++;
                        matchedScores.add(row.overall());
                    }
                    case "missing" -> {
                        missing++;
                        missingScores.add(row.overall());
                    }
                    default -> partial++;
                }
            }

            double avgMatched = average(matchedScores);
            double avgMissing = average(missingScores);
            double lift = matchedScores.isEmpty() || missingScores.isEmpty()
                ? 0.0 : round(avgMatched - avgMissing);
            double matchedRate = samples == 0 ? 0.0 : round(matched / (double) samples);
            boolean effective = samples >= minSamples
                && matched >= minGroup
                && missing >= minGroup
                && lift >= minLift;

            int outcomeSamples = 0;
            int outcomeMatched = 0;
            int outcomePartial = 0;
            int outcomeMissing = 0;
            for (KeywordObservation row : outcomeGrouped.getOrDefault(key, Map.of()).values()) {
                outcomeSamples++;
                String status = row.status() == null ? "" : row.status().trim().toLowerCase(Locale.ROOT);
                switch (status) {
                    case "matched" -> outcomeMatched++;
                    case "missing" -> outcomeMissing++;
                    default -> outcomePartial++;
                }
            }
            double outcomeMatchedRate = outcomeMatched + outcomeMissing == 0
                ? 0.0 : round(outcomeMatched / (double) (outcomeMatched + outcomeMissing));

            keywords.add(new KeywordEvidence(
                displayTerms.getOrDefault(key, key),
                families.get(key),
                samples,
                matched,
                partial,
                missing,
                matchedRate,
                round(avgMatched),
                round(avgMissing),
                lift,
                effective,
                reason(samples, matched, missing, lift, effective),
                outcomeSamples,
                outcomeMatched,
                outcomePartial,
                outcomeMissing,
                outcomeMatchedRate
            ));
        }

        keywords.sort(Comparator
            .comparing(KeywordEvidence::effective).reversed()
            .thenComparing(Comparator.comparingDouble(KeywordEvidence::lift).reversed())
            .thenComparing(Comparator.comparingInt(KeywordEvidence::samples).reversed())
            .thenComparing(KeywordEvidence::term, String.CASE_INSENSITIVE_ORDER));

        return new Snapshot(
            Instant.now().toString(),
            sampleIds.size(),
            outcomeSampleIds.size(),
            minSamples,
            minGroup,
            minLift,
            List.copyOf(keywords)
        );
    }

    private String reason(int samples, int matched, int missing, double lift, boolean effective) {
        if (effective) {
            return "enough evidence: " + samples + " samples, lift " + lift;
        }
        if (samples < minSamples) {
            return "needs at least " + minSamples + " samples; has " + samples;
        }
        if (matched < minGroup || missing < minGroup) {
            return "needs at least " + minGroup + " matched and " + minGroup
                + " missing samples; has " + matched + " matched and " + missing + " missing";
        }
        return "score lift is " + lift + "; needs at least " + minLift;
    }

    private static double average(List<Integer> values) {
        return values.isEmpty() ? 0.0
            : values.stream().mapToInt(Integer::intValue).average().orElse(0.0);
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    /**
     * A tier plus the numbers behind it. The controller turns this into the
     * public {@code EditorRecommendation} DTO; keeping the evidence calculation
     * here means the HTTP layer never has to re-derive thresholds.
     */
    public record Confidence(
        EditorTier tier,
        int sampleSize,
        Double observedLift,
        int matchedSamples,
        int missingSamples,
        int minSamples,
        int minGroup,
        double minLift,
        String reason
    ) {
    }

    public record KeywordEvidence(
        String term,
        String family,
        int samples,
        int matched,
        int partial,
        int missing,
        double matchedRate,
        double avgOverallMatched,
        double avgOverallMissing,
        double lift,
        boolean effective,
        String reason,
        /** Interview/offer observations for this term; not part of the score gate. */
        int outcomeSamples,
        int outcomeMatched,
        int outcomePartial,
        int outcomeMissing,
        /** Share of progressed outcomes where the term was matched. */
        double outcomeMatchedRate
    ) {
    }

    public record Snapshot(
        String generatedAt,
        int totalSamples,
        /** Distinct tracked-job outcome events, kept separate from score samples. */
        int totalOutcomes,
        int minSamples,
        int minGroup,
        double minLift,
        List<KeywordEvidence> keywords
    ) {
    }
}
