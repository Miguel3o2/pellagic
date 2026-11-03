package com.jobagentic.service;

import com.jobagentic.model.KeywordObservation;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KeywordEffectivenessServiceTest {

    @Test
    void requiresEnoughSamplesInBothGroupsAndAPositiveLift() {
        ResumeCorpusStore store = mock(ResumeCorpusStore.class);
        when(store.readKeywordObservations()).thenReturn(List.of(
            observation("s1", "Kubernetes", "matched", 80),
            observation("s2", "Kubernetes", "matched", 80),
            observation("s3", "Kubernetes", "missing", 60),
            observation("s4", "Kubernetes", "missing", 60),
            observation("s1", "Terraform", "matched", 75),
            observation("s2", "Terraform", "missing", 65)
        ));

        KeywordEffectivenessService service = new KeywordEffectivenessService(store, 4, 2, 3.0);

        assertThat(service.isEffective("kubernetes")).isTrue();
        assertThat(service.isEffective("KUBERNETES")).isTrue();
        assertThat(service.isEffective("Terraform")).isFalse();
        assertThat(service.snapshot().totalSamples()).isEqualTo(4);
        assertThat(service.snapshot().keywords())
            .extracting(KeywordEffectivenessService.KeywordEvidence::term)
            .containsExactlyInAnyOrder("Kubernetes", "Terraform");
    }

    @Test
    void aHighScoreWithNoLiftIsNotEvidence() {
        ResumeCorpusStore store = mock(ResumeCorpusStore.class);
        when(store.readKeywordObservations()).thenReturn(List.of(
            observation("s1", "Kubernetes", "matched", 80),
            observation("s2", "Kubernetes", "matched", 80),
            observation("s3", "Kubernetes", "missing", 80),
            observation("s4", "Kubernetes", "missing", 80)
        ));

        KeywordEffectivenessService service = new KeywordEffectivenessService(store, 4, 2, 3.0);

        assertThat(service.isEffective("Kubernetes")).isFalse();
        assertThat(service.snapshot().keywords().get(0).reason()).contains("score lift");
    }

    @Test
    void anEmptyCorpusNeverMakesAKeywordEffective() {
        ResumeCorpusStore store = mock(ResumeCorpusStore.class);
        when(store.readKeywordObservations()).thenReturn(List.of());

        KeywordEffectivenessService service = new KeywordEffectivenessService(store, 20, 5, 3.0);

        assertThat(service.isEffective("Kubernetes")).isFalse();
        assertThat(service.snapshot().totalSamples()).isZero();
        assertThat(service.snapshot().keywords()).isEmpty();
    }

    @Test
    void outcomeRowsAreSeparateFromTheScoreGate() {
        ResumeCorpusStore store = mock(ResumeCorpusStore.class);
        when(store.readKeywordObservations()).thenReturn(List.of(
            observation("s1", "Kubernetes", "matched", 80),
            observation("s2", "Kubernetes", "missing", 60),
            outcome("o1", "Kubernetes", "matched", 80, "INTERVIEWING"),
            outcome("o2", "Kubernetes", "missing", 60, "OFFER")
        ));

        KeywordEffectivenessService service = new KeywordEffectivenessService(store, 20, 5, 3.0);
        KeywordEffectivenessService.Snapshot snapshot = service.snapshot();

        assertThat(snapshot.totalSamples()).isEqualTo(2);
        assertThat(snapshot.totalOutcomes()).isEqualTo(2);
        assertThat(snapshot.keywords().get(0).samples()).isEqualTo(2);
        assertThat(snapshot.keywords().get(0).outcomeSamples()).isEqualTo(2);
        assertThat(snapshot.keywords().get(0).outcomeMatched()).isEqualTo(1);
        assertThat(snapshot.keywords().get(0).outcomeMissing()).isEqualTo(1);
        assertThat(snapshot.keywords().get(0).outcomeMatchedRate()).isEqualTo(0.5);
        assertThat(service.isEffective("Kubernetes")).isFalse();
    }

    private static KeywordObservation outcome(String sampleId,
                                               String term,
                                               String status,
                                               int overall,
                                               String outcome) {
        return new KeywordObservation(
            sampleId,
            Instant.now().toString(),
            "subject-hash",
            "",
            term,
            "test",
            status,
            overall,
            "good",
            "Senior Machine Learning Engineer",
            "Search",
            "Senior",
            outcome
        );
    }

    private static KeywordObservation observation(String sampleId,
                                                   String term,
                                                   String status,
                                                   int overall) {
        return new KeywordObservation(
            sampleId,
            Instant.now().toString(),
            "subject-hash",
            "hash-" + sampleId,
            term,
            "test",
            status,
            overall,
            "good",
            "Senior Machine Learning Engineer",
            "Search",
            "Senior"
        );
    }
}
