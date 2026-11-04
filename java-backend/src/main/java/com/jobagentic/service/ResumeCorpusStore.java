package com.jobagentic.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.dto.EvaluationRequest;
import com.jobagentic.dto.SuggestionFeedbackRequest;
import com.jobagentic.model.EditorTier;
import com.jobagentic.model.EvaluationReport;
import com.jobagentic.model.KeywordHit;
import com.jobagentic.model.KeywordObservation;
import com.jobagentic.model.KeywordStatus;
import com.jobagentic.model.StoredResumeSample;
import com.jobagentic.model.SuggestionFeedback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Opt-in storage for consented resume submissions.
 *
 * <p>Nothing reaches disk unless the caller sent {@code consentToTraining=true}
 * and the operator supplied a valid AES-256 key. The raw resume is written as
 * AES-GCM encrypted JSONL; a separate, de-identified keyword observation file
 * is written in clear text so the effectiveness analysis can run without
 * decrypting resumes. AI suggestion feedback is a third, separate stream: it
 * records what a person did with a suggestion, never a score-lift sample. All
 * three live outside the web root, under a directory whose permissions are
 * narrowed to the service account where the filesystem supports it.
 *
 * <p>Samples are one file each, named with a one-way account hash and the
 * sample id. That shape makes deletion exact: removing an account can delete
 * every file whose name begins with that hash without decrypting or rewriting
 * the rest of the corpus.
 *
 * <p>The store is deliberately fail-closed for storage and fail-open for the
 * evaluation: a write failure is logged and the report is still returned. The
 * applicant's score must never depend on whether the optional corpus write
 * succeeded.
 */
@Service
public class ResumeCorpusStore {

    private static final Logger logger = LoggerFactory.getLogger(ResumeCorpusStore.class);

    /** Bump when the consent text materially changes. */
    static final String CONSENT_VERSION = "2026-10-30";

    private static final int AES_KEY_BYTES = 32;
    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final String RESUME_DIR_PREFIX = "resumes-";
    private static final String OBSERVATION_DIR_PREFIX = "keyword-observations-";
    private static final String FEEDBACK_DIR_PREFIX = "suggestion-feedback-";
    private static final Pattern MONTHLY_DIRECTORY = Pattern.compile(
        "(?:resumes|keyword-observations|suggestion-feedback)-(\\d{4})-(\\d{2})");
    private static final Pattern SUBJECT_HASH = Pattern.compile("[0-9a-f]{64}");

    private final boolean enabled;
    private final Path directory;
    private final int retentionDays;
    private final int maxSamplesPerAccount;
    private final int maxFeedbackFilesPerAccount;
    private final SecretKeySpec key;
    private final ObjectMapper objectMapper;
    private final SecureRandom random = new SecureRandom();

    public ResumeCorpusStore(
            @Value("${app.training.corpus.enabled:false}") boolean enabled,
            @Value("${app.training.corpus.key:}") String keyBase64,
            @Value("${app.training.corpus.dir:./data/training/resumes}") String directory,
            @Value("${app.training.corpus.retention-days:365}") int retentionDays,
            @Value("${app.training.corpus.max-samples-per-account:500}") int maxSamplesPerAccount,
            @Value("${app.training.corpus.max-feedback-files-per-account:500}")
            int maxFeedbackFilesPerAccount,
            ObjectMapper objectMapper) {
        this.directory = Paths.get(directory).toAbsolutePath().normalize();
        this.retentionDays = Math.max(1, retentionDays);
        this.maxSamplesPerAccount = Math.max(0, maxSamplesPerAccount);
        this.maxFeedbackFilesPerAccount = Math.max(0, maxFeedbackFilesPerAccount);
        this.objectMapper = objectMapper;
        this.key = parseKey(keyBase64);
        this.enabled = enabled && key != null;

        if (enabled && key == null) {
            logger.error("TRAINING_CORPUS_ENABLED is true but TRAINING_CORPUS_KEY is missing or is not "
                + "a base64-encoded 32-byte AES key. Consented resume storage is disabled.");
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int retentionDays() {
        return retentionDays;
    }

    public String consentVersion() {
        return CONSENT_VERSION;
    }

    /**
     * A stable, one-way account identifier for corpus files. The controller
     * sets it on the request; it is never read from the request body.
     */
    public static String subjectHash(String subject) {
        String normalised = subject == null || subject.isBlank()
            ? "anonymous" : subject.trim().toLowerCase(Locale.ROOT);
        return sha256(normalised);
    }

    /**
     * Stores one evaluation if the request carries explicit consent.
     *
     * @return true only when both the encrypted sample and its observations were written
     */
    public boolean store(EvaluationRequest request, EvaluationReport report, String source) {
        if (!enabled || request == null || report == null || !request.isConsentToTraining()) {
            return false;
        }
        String resumeText = request.getResumeText();
        if (resumeText == null || resumeText.isBlank()) {
            return false;
        }

        // The hash is set by the controller from the authenticated account. A
        // request without one (an anonymous API caller) is not stored: the
        // corpus must be deletable when that account is deleted.
        String subjectHash = request.getConsentSubjectHash();
        if (subjectHash == null || !SUBJECT_HASH.matcher(subjectHash).matches()) {
            return false;
        }

        String sampleId = UUID.randomUUID().toString();
        String submittedAt = Instant.now().toString();
        String resumeHash = sha256(resumeText);
        String month = YearMonth.now(ZoneOffset.UTC).toString();

        try {
            purgeExpiredFiles();
            if (overQuota(subjectHash, RESUME_DIR_PREFIX, ".jsonl.enc", maxSamplesPerAccount)) {
                logger.warn("Consented corpus quota reached for an account; sample not stored.");
                return false;
            }

            List<KeywordObservation> observations = observationsFor(
                sampleId, submittedAt, subjectHash, resumeHash, request, report);

            StoredResumeSample sample = new StoredResumeSample(
                1,
                sampleId,
                submittedAt,
                subjectHash,
                CONSENT_VERSION,
                normaliseSource(source),
                resumeText,
                resumeHash,
                request.getJob() == null ? null : request.getJob().getTitle(),
                request.getJob() == null ? null : request.getJob().getDomain(),
                request.getJob() == null ? null : request.getJob().getSeniority(),
                report.getOverall(),
                report.getVerdict() == null ? "" : report.getVerdict().name().toLowerCase(Locale.ROOT),
                countWords(resumeText),
                observations
            );

            String plaintext = objectMapper.writeValueAsString(sample);
            String envelope = encrypt(plaintext);
            Path resumeFile = directory
                .resolve(RESUME_DIR_PREFIX + month)
                .resolve(subjectHash + "-" + sampleId + ".jsonl.enc");
            appendLine(resumeFile, envelope);

            Path observationFile = directory
                .resolve(OBSERVATION_DIR_PREFIX + month)
                .resolve(subjectHash + "-" + sampleId + ".jsonl");
            for (KeywordObservation observation : observations) {
                appendLine(observationFile, objectMapper.writeValueAsString(observation));
            }
            return true;
        } catch (Exception e) {
            // Never include the resume or the plaintext record in the log.
            logger.error("Could not store consented resume sample {}: {}", sampleId, e.toString());
            return false;
        }
    }

    /**
     * Records that an application using a consented report reached an interview
     * or an offer. The row keeps only the same de-identified keyword fields as an
     * evaluation observation plus the outcome label, so the analysis can ask
     * which terms appeared in applications that progressed without ever reading
     * a resume or an address.
     *
     * <p>Returns false when the corpus is off, the report was not consented to,
     * or there are no keywords. That is the normal case for most accounts, not
     * an error.
     */
    public boolean recordOutcome(String subjectHash,
                                 Long trackedJobId,
                                 String outcome,
                                 String reportJson) {
        if (!enabled || trackedJobId == null || reportJson == null || reportJson.isBlank()
            || subjectHash == null || !SUBJECT_HASH.matcher(subjectHash).matches()) {
            return false;
        }
        String label = outcome == null ? "" : outcome.trim().toUpperCase(Locale.ROOT);
        if (!"INTERVIEWING".equals(label) && !"OFFER".equals(label)) {
            return false;
        }

        try {
            EvaluationReport report = objectMapper.readValue(reportJson, EvaluationReport.class);
            if (!Boolean.TRUE.equals(report.getConsentToTraining()) || report.getKeywords() == null
                || report.getKeywords().isEmpty()) {
                return false;
            }
            purgeExpiredFiles();
            if (overQuota(subjectHash, OBSERVATION_DIR_PREFIX, ".jsonl", maxSamplesPerAccount)) {
                logger.warn("Consented corpus quota reached for an account; outcome not recorded.");
                return false;
            }

            String sampleId = "tracked-" + trackedJobId + "-" + label.toLowerCase(Locale.ROOT)
                + "-" + UUID.randomUUID();
            String submittedAt = Instant.now().toString();
            String month = YearMonth.now(ZoneOffset.UTC).toString();
            String jobTitle = report.getJob() == null ? null : report.getJob().getTitle();
            String jobDomain = report.getJob() == null ? null : report.getJob().getDomain();
            String jobSeniority = report.getJob() == null ? null : report.getJob().getSeniority();
            String verdict = report.getVerdict() == null
                ? "" : report.getVerdict().name().toLowerCase(Locale.ROOT);

            Path observationFile = directory
                .resolve(OBSERVATION_DIR_PREFIX + month)
                .resolve(subjectHash + "-" + sampleId + ".jsonl");
            int written = 0;
            for (KeywordHit hit : report.getKeywords()) {
                if (hit == null || hit.getTerm() == null || hit.getTerm().isBlank()) {
                    continue;
                }
                KeywordObservation observation = new KeywordObservation(
                    sampleId,
                    submittedAt,
                    subjectHash,
                    "",
                    hit.getTerm().trim(),
                    hit.getFamily(),
                    hit.getStatus() == null ? "" : hit.getStatus().name().toLowerCase(Locale.ROOT),
                    report.getOverall(),
                    verdict,
                    jobTitle,
                    jobDomain,
                    jobSeniority,
                    label
                );
                appendLine(observationFile, objectMapper.writeValueAsString(observation));
                written++;
            }
            return written > 0;
        } catch (Exception e) {
            // The report is already de-identified by the time it reaches here, but
            // keep the log to the failure type rather than the content.
            logger.warn("Could not record a keyword outcome for a tracked job: {}", e.toString());
            return false;
        }
    }

    /**
     * Records what a person did with the AI suggestions they were shown.
     *
     * <p>This is deliberately a separate stream from {@link KeywordObservation}.
     * Accepting a suggestion is not proof that the term improves a score, and it
     * must never be counted as a score-lift sample. The row keeps the tier and
     * the evidence the panel displayed, plus coarse posting context, so the
     * feedback can be interpreted without a resume or a job description.
     *
     * <p>Returns the number of rows written. Zero is the normal answer when the
     * corpus is off, consent is absent, or the payload is not reviewable.
     */
    public int recordSuggestionFeedback(String subjectHash, SuggestionFeedbackRequest request) {
        if (!enabled || request == null || !request.isConsentToTraining()
            || subjectHash == null || !SUBJECT_HASH.matcher(subjectHash).matches()) {
            return 0;
        }
        if (request.getAction() == null || request.getRecommendations() == null
            || request.getRecommendations().isEmpty()) {
            return 0;
        }

        for (SuggestionFeedbackRequest.Item item : request.getRecommendations()) {
            if (item == null || item.getKeyword() == null || item.getKeyword().isBlank()
                || item.getTier() == null
                || (item.getTier() != EditorTier.VERIFIED && item.getTier() != EditorTier.SUGGESTED)
                || item.getSampleSize() < 0
                || item.getMatchedSamples() < 0
                || item.getMissingSamples() < 0
                || (item.getObservedLift() != null && !Double.isFinite(item.getObservedLift()))) {
                return 0;
            }
        }

        String feedbackId = "feedback-" + UUID.randomUUID();
        String submittedAt = Instant.now().toString();
        String month = YearMonth.now(ZoneOffset.UTC).toString();
        Path feedbackFile = directory
            .resolve(FEEDBACK_DIR_PREFIX + month)
            .resolve(subjectHash + "-" + feedbackId + ".jsonl");

        int written = 0;
        try {
            purgeExpiredFiles();
            if (overQuota(subjectHash, FEEDBACK_DIR_PREFIX, ".jsonl",
                maxFeedbackFilesPerAccount)) {
                logger.warn("Suggestion feedback quota reached for an account; submission not recorded.");
                return 0;
            }
            for (SuggestionFeedbackRequest.Item item : request.getRecommendations()) {
                SuggestionFeedback feedback = new SuggestionFeedback(
                    feedbackId,
                    submittedAt,
                    subjectHash,
                    CONSENT_VERSION,
                    request.getAction().name(),
                    item.getKeyword().trim(),
                    item.getTier().name(),
                    item.getSampleSize(),
                    item.getObservedLift(),
                    item.getMatchedSamples(),
                    item.getMissingSamples(),
                    trimToNull(request.getJobTitle()),
                    trimToNull(request.getJobCompany()),
                    trimToNull(request.getJobDomain()),
                    trimToNull(request.getJobSeniority())
                );
                appendLine(feedbackFile, objectMapper.writeValueAsString(feedback));
                written++;
            }
            return written;
        } catch (Exception e) {
            // The feedback rows are de-identified, but keep the log to the
            // failure type rather than echoing the payload.
            logger.warn("Could not record AI suggestion feedback: {}", e.toString());
            return 0;
        }
    }

    /**
     * Moves an account's corpus files to a new subject hash after a confirmed
     * email change. Without this, deleting the account later would find nothing
     * under the new hash and leave the old consented files behind.
     */
    public int renameSubjectHash(String oldHash, String newHash) {
        if (!enabled || oldHash == null || newHash == null
            || !SUBJECT_HASH.matcher(oldHash).matches()
            || !SUBJECT_HASH.matcher(newHash).matches()
            || oldHash.equals(newHash)) {
            return 0;
        }
        String prefix = oldHash + "-";
        int renamed = 0;
        try (Stream<Path> files = Files.walk(directory, 2)) {
            List<Path> matches = files
                .filter(Files::isRegularFile)
                .filter(path -> path.getFileName().toString().startsWith(prefix))
                .toList();
            for (Path file : matches) {
                String name = file.getFileName().toString();
                Path target = file.resolveSibling(newHash + name.substring(oldHash.length()));
                Files.move(file, target);
                renamed++;
            }
        } catch (IOException e) {
            logger.warn("Could not move corpus files to a new account hash: {}", e.toString());
        }
        return renamed;
    }

    /**
     * Reads every in-retention encrypted sample. Used by tests and by an
     * operator export; no API exposes this.
     */
    public List<StoredResumeSample> readSamples() {
        List<StoredResumeSample> samples = new ArrayList<>();
        for (Path file : corpusFiles(RESUME_DIR_PREFIX, ".jsonl.enc")) {
            for (String line : readLines(file)) {
                try {
                    String plaintext = decrypt(line);
                    StoredResumeSample sample = objectMapper.readValue(plaintext, StoredResumeSample.class);
                    if (withinRetention(sample.submittedAt())) {
                        samples.add(sample);
                    }
                } catch (Exception e) {
                    logger.warn("Skipping an unreadable encrypted resume line in {}: {}",
                        file.getFileName(), e.getClass().getSimpleName());
                }
            }
        }
        return samples;
    }

    /**
     * Reads the de-identified observations that feed the keyword analysis.
     * These rows never contain resume text.
     */
    public List<KeywordObservation> readKeywordObservations() {
        List<KeywordObservation> observations = new ArrayList<>();
        for (Path file : corpusFiles(OBSERVATION_DIR_PREFIX, ".jsonl")) {
            for (String line : readLines(file)) {
                try {
                    KeywordObservation observation =
                        objectMapper.readValue(line, KeywordObservation.class);
                    if (withinRetention(observation.submittedAt())) {
                        observations.add(observation);
                    }
                } catch (Exception e) {
                    logger.warn("Skipping an unreadable keyword observation in {}: {}",
                        file.getFileName(), e.getClass().getSimpleName());
                }
            }
        }
        return observations;
    }

    /**
     * Reads the de-identified AI suggestion feedback. Used by tests and by an
     * operator export; the effectiveness gate never reads this stream.
     */
    public List<SuggestionFeedback> readSuggestionFeedback() {
        List<SuggestionFeedback> feedback = new ArrayList<>();
        for (Path file : corpusFiles(FEEDBACK_DIR_PREFIX, ".jsonl")) {
            for (String line : readLines(file)) {
                try {
                    SuggestionFeedback row = objectMapper.readValue(line, SuggestionFeedback.class);
                    if (withinRetention(row.submittedAt())) {
                        feedback.add(row);
                    }
                } catch (Exception e) {
                    logger.warn("Skipping an unreadable suggestion feedback row in {}: {}",
                        file.getFileName(), e.getClass().getSimpleName());
                }
            }
        }
        return feedback;
    }

    /**
     * Deletes every sample and observation belonging to one account hash.
     *
     * <p>Called when an account is deleted. The hash is the same one written
     * into the file names, so this is an exact file delete rather than a scan
     * through decrypted resume text.
     *
     * @return the number of files removed
     */
    public int deleteBySubjectHash(String subjectHash) {
        if (!enabled || subjectHash == null || !SUBJECT_HASH.matcher(subjectHash).matches()) {
            return 0;
        }
        String prefix = subjectHash + "-";
        int deleted = 0;
        try (Stream<Path> files = Files.walk(directory, 2)) {
            List<Path> matches = files
                .filter(Files::isRegularFile)
                .filter(path -> path.getFileName().toString().startsWith(prefix))
                .toList();
            for (Path file : matches) {
                if (Files.deleteIfExists(file)) {
                    deleted++;
                }
            }
            removeEmptyMonthDirectories();
        } catch (IOException e) {
            logger.warn("Could not delete corpus files for an account: {}", e.toString());
        }
        return deleted;
    }

    private List<KeywordObservation> observationsFor(String sampleId,
                                                      String submittedAt,
                                                      String subjectHash,
                                                      String resumeHash,
                                                      EvaluationRequest request,
                                                      EvaluationReport report) {
        List<KeywordObservation> observations = new ArrayList<>();
        if (report.getKeywords() == null) {
            return observations;
        }
        String jobTitle = request.getJob() == null ? null : request.getJob().getTitle();
        String jobDomain = request.getJob() == null ? null : request.getJob().getDomain();
        String jobSeniority = request.getJob() == null ? null : request.getJob().getSeniority();
        String verdict = report.getVerdict() == null
            ? "" : report.getVerdict().name().toLowerCase(Locale.ROOT);

        for (KeywordHit hit : report.getKeywords()) {
            if (hit == null || hit.getTerm() == null || hit.getTerm().isBlank()) {
                continue;
            }
            KeywordStatus status = hit.getStatus();
            observations.add(new KeywordObservation(
                sampleId,
                submittedAt,
                subjectHash,
                resumeHash,
                hit.getTerm().trim(),
                hit.getFamily(),
                status == null ? "missing" : status.value(),
                report.getOverall(),
                verdict,
                jobTitle,
                jobDomain,
                jobSeniority
            ));
        }
        return observations;
    }

    /**
     * True when this account already owns {@code max} files of one kind.
     *
     * <p>Files are counted by the subject hash in their name rather than by
     * decrypting them, so the check stays cheap and works after a key rotation.
     * A zero or negative ceiling means unlimited.
     */
    private boolean overQuota(String subjectHash, String directoryPrefix, String suffix, int max) {
        if (max <= 0) {
            return false;
        }
        String prefix = subjectHash + "-";
        long count = corpusFiles(directoryPrefix, suffix).stream()
            .filter(path -> path.getFileName().toString().startsWith(prefix))
            .count();
        return count >= max;
    }

    private List<Path> corpusFiles(String directoryPrefix, String suffix) {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.walk(directory, 2)) {
            return files
                .filter(Files::isRegularFile)
                .filter(path -> path.getFileName().toString().endsWith(suffix))
                .filter(path -> path.getParent() != null
                    && path.getParent().getFileName().toString().startsWith(directoryPrefix))
                .sorted()
                .toList();
        } catch (IOException e) {
            logger.warn("Could not read the corpus directory: {}", e.toString());
            return List.of();
        }
    }

    private void appendLine(Path file, String line) throws IOException {
        Files.createDirectories(file.getParent());
        protect(file.getParent(), true);
        Files.writeString(file, line + System.lineSeparator(), StandardCharsets.UTF_8,
            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        protect(file, false);
    }

    private List<String> readLines(Path file) {
        try {
            return Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                .map(String::trim)
                .filter(line -> !line.isEmpty())
                .toList();
        } catch (IOException e) {
            logger.warn("Could not read {}: {}", file.getFileName(), e.getClass().getSimpleName());
            return List.of();
        }
    }

    private void purgeExpiredFiles() {
        if (!Files.isDirectory(directory)) {
            return;
        }
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);
        try (Stream<Path> children = Files.list(directory)) {
            children.filter(Files::isDirectory).forEach(path -> {
                Matcher matcher = MONTHLY_DIRECTORY.matcher(path.getFileName().toString());
                if (!matcher.matches()) {
                    return;
                }
                try {
                    YearMonth month = YearMonth.of(
                        Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)));
                    if (month.atEndOfMonth().atStartOfDay().toInstant(ZoneOffset.UTC).isBefore(cutoff)) {
                        deleteRecursively(path);
                    }
                } catch (Exception e) {
                    logger.debug("Could not evaluate corpus directory age for {}: {}",
                        path.getFileName(), e.getClass().getSimpleName());
                }
            });
        } catch (IOException e) {
            logger.debug("Could not purge expired corpus files: {}", e.toString());
        }
    }

    private void removeEmptyMonthDirectories() {
        try (Stream<Path> children = Files.list(directory)) {
            children.filter(Files::isDirectory).forEach(path -> {
                try (Stream<Path> entries = Files.list(path)) {
                    if (entries.findAny().isEmpty()) {
                        Files.deleteIfExists(path);
                    }
                } catch (IOException ignored) {
                    // A directory that cannot be inspected is left alone.
                }
            });
        } catch (IOException ignored) {
            // Nothing to clean up.
        }
    }

    private void deleteRecursively(Path path) throws IOException {
        try (Stream<Path> files = Files.walk(path)) {
            for (Path entry : files.sorted((a, b) -> b.compareTo(a)).toList()) {
                Files.deleteIfExists(entry);
            }
        }
    }

    private boolean withinRetention(String submittedAt) {
        if (submittedAt == null || submittedAt.isBlank()) {
            return false;
        }
        try {
            return Instant.parse(submittedAt)
                .isAfter(Instant.now().minus(retentionDays, ChronoUnit.DAYS));
        } catch (Exception e) {
            return false;
        }
    }

    private String encrypt(String plaintext) throws GeneralSecurityException, IOException {
        byte[] iv = new byte[GCM_IV_BYTES];
        random.nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
        byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
        EncryptedEnvelope envelope = new EncryptedEnvelope(
            1,
            Base64.getEncoder().encodeToString(iv),
            Base64.getEncoder().encodeToString(ciphertext));
        return objectMapper.writeValueAsString(envelope);
    }

    private String decrypt(String line) throws GeneralSecurityException, IOException {
        EncryptedEnvelope envelope = objectMapper.readValue(line, EncryptedEnvelope.class);
        if (envelope.v() != 1) {
            throw new GeneralSecurityException("Unsupported corpus envelope version");
        }
        byte[] iv = Base64.getDecoder().decode(envelope.iv());
        byte[] ciphertext = Base64.getDecoder().decode(envelope.data());
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
        return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
    }

    private static SecretKeySpec parseKey(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(value.trim());
            return bytes.length == AES_KEY_BYTES
                ? new SecretKeySpec(bytes, "AES")
                : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    private static int countWords(String text) {
        String trimmed = text == null ? "" : text.trim();
        return trimmed.isEmpty() ? 0 : trimmed.split("\\s+").length;
    }

    private static String normaliseSource(String source) {
        if (source == null || source.isBlank()) {
            return "unknown";
        }
        String trimmed = source.trim().toLowerCase(Locale.ROOT);
        return trimmed.length() > 32 ? trimmed.substring(0, 32) : trimmed;
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    /**
     * Best-effort owner-only permissions. POSIX is exact; Windows ACLs are
     * narrowed to the owner. A filesystem that supports neither is left as the
     * service account's default, and the failure is logged at debug level.
     */
    private void protect(Path path, boolean isDirectory) {
        try {
            if (Files.getFileStore(path).supportsFileAttributeView(PosixFileAttributeView.class)) {
                Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(
                    isDirectory ? "rwx------" : "rw-------"));
                return;
            }
        } catch (Exception ignored) {
            // Fall through to ACLs.
        }

        try {
            AclFileAttributeView view = Files.getFileAttributeView(path, AclFileAttributeView.class);
            if (view == null) {
                return;
            }
            UserPrincipal owner = view.getOwner();
            AclEntry entry = AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(owner)
                .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                .build();
            view.setAcl(List.of(entry));
        } catch (Exception e) {
            logger.debug("Could not narrow permissions on {}: {}", path.getFileName(),
                e.getClass().getSimpleName());
        }
    }

    record EncryptedEnvelope(int v, String iv, String data) {
    }
}
