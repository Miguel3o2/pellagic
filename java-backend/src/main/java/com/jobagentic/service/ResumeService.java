package com.jobagentic.service;

import com.jobagentic.dto.ResumeResponse;
import com.jobagentic.dto.ResumeSummaryResponse;
import com.jobagentic.dto.SaveResumeRequest;
import com.jobagentic.model.Resume;
import com.jobagentic.repository.ResumeRepository;
import com.jobagentic.util.Hashes;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The resume, kept as a version log.
 *
 * <p>Saving identical text returns the existing version rather than adding a
 * duplicate: a person who opens the editor and saves without changing anything
 * has not produced a new resume, and three copies of the same document make the
 * history useless. Any actual edit writes a new row, because an application
 * sent yesterday has to still be explainable by the text it used.
 *
 * <p>The log is capped at {@link #MAX_VERSIONS}. The oldest rows fall off, which
 * is safe for applications already prepared: their packet carries a frozen copy
 * of the text and the hash, so pruning a version cannot rewrite history.
 */
@Service
public class ResumeService {

    /** Enough to cover a real job search; small enough to bound the account. */
    public static final int MAX_VERSIONS = 20;

    private final ResumeRepository repository;

    public ResumeService(ResumeRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<ResumeSummaryResponse> list(Long userId) {
        List<Resume> versions = repository.findByUserIdOrderByCreatedAtDescIdDesc(userId);
        List<ResumeSummaryResponse> summaries = new ArrayList<>(versions.size());
        for (int i = 0; i < versions.size(); i++) {
            summaries.add(summary(versions.get(i), i == 0));
        }
        return summaries;
    }

    @Transactional(readOnly = true)
    public Optional<ResumeResponse> find(Long userId, Long id) {
        return repository.findByIdAndUserId(id, userId).map(ResumeService::response);
    }

    /**
     * The newest version, which is the document an evaluation or an application
     * should use. A dedicated method keeps callers from having to know that the
     * current resume is simply the first row of the history.
     */
    @Transactional(readOnly = true)
    public Optional<ResumeResponse> current(Long userId) {
        List<Resume> versions = repository.findByUserIdOrderByCreatedAtDescIdDesc(userId);
        return versions.isEmpty()
            ? Optional.empty()
            : Optional.of(response(versions.get(0)));
    }

    @Transactional
    public Saved save(Long userId, SaveResumeRequest request) {
        String content = request.getContent();
        String hash = Hashes.sha256(content);

        List<Resume> versions = repository.findByUserIdOrderByCreatedAtDescIdDesc(userId);
        if (!versions.isEmpty() && versions.get(0).getContentHash().equals(hash)) {
            return new Saved(response(versions.get(0)), false);
        }

        Resume saved = repository.save(Resume.builder()
            .userId(userId)
            .name(nameOrDefault(request.getName()))
            .content(content)
            .contentHash(hash)
            .build());

        // The list was read before this save; putting the new row at the front is
        // the same order the next read will return.
        versions.add(0, saved);
        if (versions.size() > MAX_VERSIONS) {
            repository.deleteAll(versions.subList(MAX_VERSIONS, versions.size()));
        }

        return new Saved(response(saved), true);
    }

    @Transactional
    public boolean delete(Long userId, Long id) {
        Optional<Resume> found = repository.findByIdAndUserId(id, userId);
        if (found.isEmpty()) {
            return false;
        }
        repository.delete(found.get());
        return true;
    }

    /** Whether this account has any resume for an agent to work from. */
    @Transactional(readOnly = true)
    public boolean hasAny(Long userId) {
        return repository.countByUserId(userId) > 0;
    }

    private static String nameOrDefault(String name) {
        if (name == null || name.isBlank()) {
            return "resume";
        }
        return name.trim();
    }

    private static ResumeResponse response(Resume resume) {
        return ResumeResponse.builder()
            .id(resume.getId())
            .name(resume.getName())
            .content(resume.getContent())
            .contentHash(resume.getContentHash())
            .createdAt(resume.getCreatedAt())
            .build();
    }

    private static ResumeSummaryResponse summary(Resume resume, boolean current) {
        String content = resume.getContent();
        return ResumeSummaryResponse.builder()
            .id(resume.getId())
            .name(resume.getName())
            .contentHash(resume.getContentHash())
            .characters(content.codePointCount(0, content.length()))
            .current(current)
            .createdAt(resume.getCreatedAt())
            .build();
    }

    /** The row that was written, and whether it was actually new. */
    public record Saved(ResumeResponse resume, boolean created) {
    }
}
