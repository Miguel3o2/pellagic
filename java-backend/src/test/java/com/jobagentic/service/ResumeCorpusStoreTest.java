package com.jobagentic.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.dto.EvaluationRequest;
import com.jobagentic.dto.SuggestionFeedbackRequest;
import com.jobagentic.model.EditorTier;
import com.jobagentic.model.EvaluationReport;
import com.jobagentic.model.JobPosting;
import com.jobagentic.model.KeywordHit;
import com.jobagentic.model.KeywordObservation;
import com.jobagentic.model.KeywordStatus;
import com.jobagentic.model.StoredResumeSample;
import com.jobagentic.model.SuggestionFeedback;
import com.jobagentic.model.SuggestionFeedbackAction;
import com.jobagentic.model.Verdict;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The corpus is the one place the product keeps a resume after the request has
 * finished, so the tests are about the conditions around that write: explicit
 * consent, encryption, and a separate de-identified observation stream.
 */
class ResumeCorpusStoreTest {

    @TempDir
    Path tempDir;

    private final ObjectMapper mapper = new ObjectMapper();
    private final String key = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void storesAnEncryptedSampleOnlyWhenConsentIsExplicit() throws Exception {
        ResumeCorpusStore store = store(true, key);
        EvaluationRequest request = request(true);

        assertThat(store.store(request, report(), "paste")).isTrue();

        List<StoredResumeSample> samples = store.readSamples();
        assertThat(samples).hasSize(1);
        assertThat(samples.get(0).resumeText()).contains("secret-marker");
        assertThat(samples.get(0).consentVersion()).isEqualTo(ResumeCorpusStore.CONSENT_VERSION);
        assertThat(samples.get(0).keywords()).hasSize(2);

        String encrypted = readOnlyFile("resumes-", ".jsonl.enc");
        assertThat(encrypted).doesNotContain("secret-marker").doesNotContain("PRIYA RAMAN");
        assertThat(encrypted).contains("\"iv\"").contains("\"data\"");

        String observations = readOnlyFile("keyword-observations-", ".jsonl");
        assertThat(observations).doesNotContain("secret-marker").doesNotContain("PRIYA RAMAN");
        assertThat(observations).contains("Kubernetes").contains("Docker");

        List<KeywordObservation> rows = store.readKeywordObservations();
        assertThat(rows).hasSize(2);
        assertThat(rows).allMatch(row -> row.resumeSha256() != null && !row.resumeSha256().isBlank());
    }

    @Test
    void aRequestWithoutConsentWritesNothing() {
        ResumeCorpusStore store = store(true, key);

        assertThat(store.store(request(false), report(), "paste")).isFalse();
        assertThat(store.readSamples()).isEmpty();
        assertThat(store.readKeywordObservations()).isEmpty();
    }

    @Test
    void deletingAnAccountRemovesOnlyThatAccountsSamples() {
        ResumeCorpusStore store = store(true, key);
        String priya = ResumeCorpusStore.subjectHash("priya.raman@example.com");
        String other = ResumeCorpusStore.subjectHash("other@example.com");

        assertThat(store.store(request(true), report(), "paste")).isTrue();
        assertThat(store.store(request(true, "other@example.com"), report(), "paste")).isTrue();
        assertThat(store.readSamples()).hasSize(2);

        assertThat(store.deleteBySubjectHash(priya)).isEqualTo(2);

        assertThat(store.readSamples()).hasSize(1);
        assertThat(store.readSamples().get(0).consentSubjectHash()).isEqualTo(other);
    }

    @Test
    void aRequestWithoutAnAccountHashIsNotStored() {
        ResumeCorpusStore store = store(true, key);
        EvaluationRequest anonymous = request(true);
        anonymous.setConsentSubjectHash(null);

        assertThat(store.store(anonymous, report(), "paste")).isFalse();
        assertThat(store.readSamples()).isEmpty();
        assertThat(store.readKeywordObservations()).isEmpty();
    }

    @Test
    void recordsSuggestionFeedbackOnlyWhenConsentedAndKeepsItOutOfScoreObservations() throws Exception {
        ResumeCorpusStore store = store(true, key);
        String subject = ResumeCorpusStore.subjectHash("priya.raman@example.com");

        assertThat(store.recordSuggestionFeedback(subject, feedbackRequest(true))).isEqualTo(2);

        List<SuggestionFeedback> feedback = store.readSuggestionFeedback();
        assertThat(feedback).hasSize(2);
        assertThat(feedback).extracting(SuggestionFeedback::action)
            .containsOnly(SuggestionFeedbackAction.ACCEPTED.name());
        assertThat(feedback).extracting(SuggestionFeedback::tier)
            .containsExactlyInAnyOrder(EditorTier.VERIFIED.name(), EditorTier.SUGGESTED.name());
        assertThat(feedback).allMatch(row -> row.consentSubjectHash().equals(subject));
        assertThat(feedback).allMatch(row -> row.consentVersion().equals(ResumeCorpusStore.CONSENT_VERSION));
        assertThat(feedback).allMatch(row -> row.jobTitle().equals("Senior Machine Learning Engineer"));

        // The score gate reads only keyword observations. Feedback must not
        // appear there, or an accepted suggestion would look like measured lift.
        assertThat(store.readKeywordObservations()).isEmpty();

        String file = readOnlyFile("suggestion-feedback-", ".jsonl");
        assertThat(file).contains("Kubernetes").contains("Terraform");
        assertThat(file).doesNotContain("secret-marker").doesNotContain("PRIYA RAMAN");
    }

    @Test
    void feedbackWithoutConsentOrWithAnUnreviewableTierWritesNothing() {
        ResumeCorpusStore store = store(true, key);
        String subject = ResumeCorpusStore.subjectHash("priya.raman@example.com");

        assertThat(store.recordSuggestionFeedback(subject, feedbackRequest(false))).isZero();

        SuggestionFeedbackRequest invalid = feedbackRequest(true);
        invalid.getRecommendations().get(0).setTier(EditorTier.MATCHED);
        assertThat(store.recordSuggestionFeedback(subject, invalid)).isZero();

        assertThat(store.readSuggestionFeedback()).isEmpty();
    }

    @Test
    void deletingAnAccountRemovesItsSuggestionFeedback() {
        ResumeCorpusStore store = store(true, key);
        String priya = ResumeCorpusStore.subjectHash("priya.raman@example.com");
        String other = ResumeCorpusStore.subjectHash("other@example.com");

        assertThat(store.recordSuggestionFeedback(priya, feedbackRequest(true))).isEqualTo(2);
        assertThat(store.recordSuggestionFeedback(other, feedbackRequest(true))).isEqualTo(2);

        assertThat(store.deleteBySubjectHash(priya)).isEqualTo(1);
        assertThat(store.readSuggestionFeedback())
            .extracting(SuggestionFeedback::consentSubjectHash)
            .containsOnly(other);
    }

    @Test
    void stopsStoringSamplesAtThePerAccountQuota() {
        ResumeCorpusStore store = storeWithQuota(2, 500);

        assertThat(store.store(request(true), report(), "paste")).isTrue();
        assertThat(store.store(request(true), report(), "paste")).isTrue();
        assertThat(store.store(request(true), report(), "paste")).isFalse();

        assertThat(store.readSamples()).hasSize(2);
    }

    @Test
    void stopsRecordingFeedbackAtThePerAccountQuotaWithoutBlockingAnotherAccount() {
        ResumeCorpusStore store = storeWithQuota(500, 2);
        String subject = ResumeCorpusStore.subjectHash("priya.raman@example.com");

        assertThat(store.recordSuggestionFeedback(subject, feedbackRequest(true))).isEqualTo(2);
        assertThat(store.recordSuggestionFeedback(subject, feedbackRequest(true))).isEqualTo(2);
        assertThat(store.recordSuggestionFeedback(subject, feedbackRequest(true))).isZero();

        String other = ResumeCorpusStore.subjectHash("other@example.com");
        assertThat(store.recordSuggestionFeedback(other, feedbackRequest(true))).isEqualTo(2);
    }

    @Test
    void aMissingOrInvalidKeyLeavesStorageDisabled() {
        ResumeCorpusStore noKey = store(true, "");
        ResumeCorpusStore badKey = store(true, "not-base64");
        ResumeCorpusStore off = store(false, key);

        assertThat(noKey.isEnabled()).isFalse();
        assertThat(badKey.isEnabled()).isFalse();
        assertThat(off.isEnabled()).isFalse();
        assertThat(noKey.store(request(true), report(), "paste")).isFalse();
        assertThat(badKey.store(request(true), report(), "paste")).isFalse();
        assertThat(off.store(request(true), report(), "paste")).isFalse();
    }

    private ResumeCorpusStore store(boolean enabled, String keyValue) {
        return new ResumeCorpusStore(enabled, keyValue, tempDir.toString(), 365, 500, 500, mapper);
    }

    private ResumeCorpusStore storeWithQuota(int maxSamples, int maxFeedback) {
        return new ResumeCorpusStore(true, key, tempDir.toString(), 365,
            maxSamples, maxFeedback, mapper);
    }

    private EvaluationRequest request(boolean consent) {
        return request(consent, "priya.raman@example.com");
    }

    private EvaluationRequest request(boolean consent, String subject) {
        return EvaluationRequest.builder()
            .resumeText("""
                PRIYA RAMAN
                priya.raman@example.com

                EXPERIENCE
                - Packaged the inference service as a Docker image.

                SKILLS
                Python, Docker
                secret-marker
                """)
            .resumeName("priya-raman.txt")
            .job(JobPosting.builder()
                .title("Senior Machine Learning Engineer")
                .domain("Search")
                .seniority("Senior")
                .description("We need Kubernetes and Terraform for this ranking role.")
                .build())
            .consentToTraining(consent)
            .consentSubjectHash(ResumeCorpusStore.subjectHash(subject))
            .build();
    }

    private SuggestionFeedbackRequest feedbackRequest(boolean consent) {
        return SuggestionFeedbackRequest.builder()
            .action(SuggestionFeedbackAction.ACCEPTED)
            .consentToTraining(consent)
            .jobTitle("Senior Machine Learning Engineer")
            .jobCompany("Northwind")
            .jobDomain("Search")
            .jobSeniority("Senior")
            .recommendations(List.of(
                SuggestionFeedbackRequest.Item.builder()
                    .keyword("Kubernetes")
                    .tier(EditorTier.VERIFIED)
                    .sampleSize(25)
                    .observedLift(8.0)
                    .matchedSamples(12)
                    .missingSamples(13)
                    .build(),
                SuggestionFeedbackRequest.Item.builder()
                    .keyword("Terraform")
                    .tier(EditorTier.SUGGESTED)
                    .sampleSize(0)
                    .observedLift(null)
                    .matchedSamples(0)
                    .missingSamples(0)
                    .build()
            ))
            .build();
    }

    private EvaluationReport report() {
        return EvaluationReport.builder()
            .overall(72)
            .verdict(Verdict.GOOD)
            .keywords(List.of(
                KeywordHit.builder()
                    .term("Kubernetes")
                    .family("infrastructure")
                    .status(KeywordStatus.MISSING)
                    .build(),
                KeywordHit.builder()
                    .term("Docker")
                    .family("infrastructure")
                    .status(KeywordStatus.MATCHED)
                    .evidence("Packaged the inference service as a Docker image.")
                    .build()
            ))
            .build();
    }

    private String readOnlyFile(String prefix, String suffix) throws Exception {
        try (Stream<Path> files = Files.walk(tempDir)) {
            Path file = files
                .filter(Files::isRegularFile)
                .filter(path -> path.toString().contains(prefix))
                .filter(path -> path.getFileName().toString().endsWith(suffix))
                .findFirst()
                .orElseThrow();
            return Files.readString(file, StandardCharsets.UTF_8);
        }
    }
}
