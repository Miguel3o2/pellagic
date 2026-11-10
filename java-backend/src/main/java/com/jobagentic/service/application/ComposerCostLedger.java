package com.jobagentic.service.application;

import com.jobagentic.dto.AiUsageEventResponse;
import com.jobagentic.dto.AiUsageSummaryResponse;
import com.jobagentic.model.AiCompositionUsage;
import com.jobagentic.repository.AiCompositionUsageRepository;
import com.jobagentic.util.Timestamps;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Records what each model attempt cost and answers "what has this account spent?"
 *
 * <p>The composer estimates tokens from the prompt and response text. That is
 * the same estimate the per-composition cap uses, so the ledger and the cap
 * cannot tell different stories. The dollar figure is an estimate at a
 * configurable rate; it is useful for product decisions and unit economics, not
 * a replacement for the provider's invoice.
 *
 * <p>A deterministic packet spends nothing and is not written. A fallback with a
 * known token count is written because the provider may have billed for the
 * refused draft. A fallback with no token count is written with nulls so the
 * attempt is visible and counted as unknown, rather than silently dropped.
 */
@Service
public class ComposerCostLedger {

    private final AiCompositionUsageRepository usage;
    private final ComposerProperties properties;

    public ComposerCostLedger(AiCompositionUsageRepository usage, ComposerProperties properties) {
        this.usage = usage;
        this.properties = properties;
    }

    /**
     * Writes one ledger row inside the caller's prepare transaction.
     *
     * <p>If this write fails, the prepare fails with it. That is deliberate: a
     * packet that was composed but not recorded would make the cost ledger lie,
     * and a retry is visible to the customer.
     */
    public void record(Long userId, Long runId, ComposeResult result) {
        if (userId == null || result == null) {
            return;
        }
        String status = result.compositionStatus();
        if (status == null || "DETERMINISTIC".equals(status)) {
            return;
        }

        Integer tokens = result.tokenCost();
        usage.save(AiCompositionUsage.builder()
            .userId(userId)
            .runId(runId)
            .status(status)
            .model(result.model())
            .promptVersion(result.promptVersion())
            .composerVersion(result.composerVersion())
            .tokenCount(tokens)
            .costMicros(tokens == null ? null : estimatedCostMicros(tokens))
            .reason(reason(result))
            .createdAt(Timestamps.now())
            .build());
    }

    @Transactional(readOnly = true)
    public AiUsageSummaryResponse summary(Long userId) {
        LocalDateTime now = Timestamps.now();
        LocalDateTime monthStart = now.toLocalDate().withDayOfMonth(1).atStartOfDay();
        return AiUsageSummaryResponse.builder()
            .allTime(period(userId, null))
            .thisMonth(period(userId, monthStart))
            .recent(usage.findTop20ByUserIdOrderByCreatedAtDescIdDesc(userId).stream()
                .map(ComposerCostLedger::toEvent)
                .toList())
            .build();
    }

    private AiUsageSummaryResponse.Period period(Long userId, LocalDateTime since) {
        long attempts = since == null
            ? usage.countByUserId(userId)
            : usage.countByUserIdAndCreatedAtGreaterThanEqual(userId, since);
        long composed = since == null
            ? usage.countByUserIdAndStatus(userId, "COMPOSED")
            : usage.countByUserIdAndStatusAndCreatedAtGreaterThanEqual(userId, "COMPOSED", since);
        long fallbacks = since == null
            ? usage.countByUserIdAndStatus(userId, "FALLBACK")
            : usage.countByUserIdAndStatusAndCreatedAtGreaterThanEqual(userId, "FALLBACK", since);
        long knownTokens = since == null
            ? usage.sumTokenCountByUserId(userId)
            : usage.sumTokenCountByUserIdSince(userId, since);
        long unknownAttempts = since == null
            ? usage.countByUserIdAndTokenCountIsNull(userId)
            : usage.countByUserIdAndTokenCountIsNullAndCreatedAtGreaterThanEqual(userId, since);
        long costMicros = since == null
            ? usage.sumCostMicrosByUserId(userId)
            : usage.sumCostMicrosByUserIdSince(userId, since);

        return AiUsageSummaryResponse.Period.builder()
            .attempts(attempts)
            .composed(composed)
            .fallbacks(fallbacks)
            .knownTokens(knownTokens)
            .unknownAttempts(unknownAttempts)
            .estimatedCostMicros(costMicros)
            .build();
    }

    private long estimatedCostMicros(int tokens) {
        long rate = Math.max(0L, properties.getCostPer1kTokensMicros());
        return Math.round(tokens * (rate / 1000.0));
    }

    private static String reason(ComposeResult result) {
        if (!"FALLBACK".equals(result.compositionStatus())) {
            return null;
        }
        List<String> details = result.validationViolations().isEmpty()
            ? result.flags()
            : result.validationViolations();
        if (details.isEmpty()) {
            return null;
        }
        String text = String.join("; ", details);
        return text.length() <= 500 ? text : text.substring(0, 497) + "...";
    }

    private static AiUsageEventResponse toEvent(AiCompositionUsage row) {
        return AiUsageEventResponse.builder()
            .id(row.getId())
            .runId(row.getRunId())
            .status(row.getStatus())
            .model(row.getModel())
            .promptVersion(row.getPromptVersion())
            .composerVersion(row.getComposerVersion())
            .tokenCount(row.getTokenCount())
            .estimatedCostMicros(row.getCostMicros())
            .reason(row.getReason())
            .createdAt(row.getCreatedAt() == null ? null : row.getCreatedAt().toString())
            .build();
    }
}
