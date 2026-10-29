package com.jobagentic.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * An advisory score from the optional cross-encoder sidecar.
 *
 * <p>This is deliberately separate from {@link EvaluationReport#getOverall()}
 * and {@link EvaluationReport#getVerdict()}. The deterministic scorer is the
 * product's answer and its guard; the model is a second opinion that can be
 * absent, unavailable or simply wrong without changing the report.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RerankerSignal {

    /** Model output on the same 0-100 scale as the deterministic report. */
    private int score;

    /** The model's own band, not the report's verdict. */
    private Verdict verdict;

    /** Checkpoint name, so a report can say which model produced the signal. */
    private String model;

    /** Fixed provenance note. Never taken from the sidecar. */
    private String note;
}
