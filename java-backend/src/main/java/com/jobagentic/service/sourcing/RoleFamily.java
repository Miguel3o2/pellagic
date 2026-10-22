package com.jobagentic.service.sourcing;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.StringJoiner;

/**
 * A deliberately small title classifier used only by sourcing.
 *
 * <p>The scorer is lexical, and a search-ML resume can share enough vocabulary
 * with a product-manager posting to clear the same 70 threshold automation uses.
 * The score is still the score - changing it would move the published contract
 * and the TypeScript/Java parity test - so sourcing adds one separate relevance
 * check: if the posting title and every title-like line in the resume belong to
 * disjoint, confidently recognised families, the role is remembered as skipped
 * with its score and an explanation rather than saved.
 *
 * <p>The guard is deliberately conservative. An unrecognised title (Line Cook,
 * Creative Producer, Product Builder) has no family and is left to the score. A
 * resume that lists both engineering and product roles has both families, so it
 * can still match either. A manual save bypasses this entirely: it is an
 * explicit override, not a match run.
 */
public final class RoleFamily {

    public enum Family {
        ENGINEERING,
        PRODUCT,
        DESIGN,
        SALES,
        MARKETING,
        SUPPORT,
        OPERATIONS,
        FINANCE
    }

    private RoleFamily() {
    }

    /**
     * The families named by a title, or an empty set when the title is not
     * recognisable. Multiple families are possible ("Sales Engineer", "Technical
     * Support Engineer"); an overlap with the resume is enough to keep the role.
     */
    public static Set<Family> familiesIn(String text) {
        if (text == null || text.isBlank()) {
            return Set.of();
        }

        String t = " " + text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim() + " ";
        EnumSet<Family> families = EnumSet.noneOf(Family.class);

        if (hasAny(t, "customer support", "customer success", "customer experience",
            "help desk", "technical support", "product support", "support specialist",
            "support engineer", "support manager")) {
            families.add(Family.SUPPORT);
        }
        if (hasAny(t, "sales", "account executive", "business development",
            "partnerships", "revenue", "account manager", "sales development")) {
            families.add(Family.SALES);
        }
        if (hasAny(t, "marketing", "growth", "brand", "content", "communications",
            "demand generation", "social media", "product marketing")) {
            families.add(Family.MARKETING);
        }
        if (hasAny(t, "designer", "design lead", "head of design", "director of design",
            "user experience", " ux ", " ui ", "creative director")) {
            families.add(Family.DESIGN);
        }
        if (hasAny(t, "product manager", "product owner", "product lead",
            "head of product", "vp product", "vice president product",
            "product director", "director of product", "product management",
            "product strategist", "product analyst")) {
            families.add(Family.PRODUCT);
        }
        if (hasAny(t, "engineer", "engineering manager", "developer",
            "software engineer", "software development", "machine learning", " ml ",
            "data scientist", "data engineer", "data analyst", "software architect",
            "data architect", "solutions architect", "cloud architect", " sre ",
            "site reliability", "devops", "backend", "frontend", "full stack",
            "quality assurance", " qa ", "research scientist", "applied scientist",
            "security analyst", "technical staff")) {
            families.add(Family.ENGINEERING);
        }
        if (hasAny(t, "operations", "program manager", "project manager",
            "chief of staff", "business analyst", "recruiter", "recruiting",
            "recruitment", "people operations", "talent")) {
            families.add(Family.OPERATIONS);
        }
        if (hasAny(t, "finance", "financial", "accountant", "accounting",
            "underwriter", "credit risk", "risk analyst", "investment", "treasury",
            "auditor", "audit")) {
            families.add(Family.FINANCE);
        }

        return families.isEmpty() ? Set.of() : Collections.unmodifiableSet(families);
    }

    /**
     * Title-like lines in a resume. Section headings such as EXPERIENCE and
     * SKILLS are ignored, and bullets are ignored because a bullet mentioning a
     * product manager is not evidence that the person held that title.
     */
    public static Set<Family> resumeFamilies(String resumeText) {
        if (resumeText == null || resumeText.isBlank()) {
            return Set.of();
        }

        EnumSet<Family> families = EnumSet.noneOf(Family.class);
        for (String rawLine : resumeText.split("\\R")) {
            String line = rawLine.strip();
            if (line.isEmpty() || line.length() > 120) {
                continue;
            }
            if (line.startsWith("-") || line.startsWith("*") || line.startsWith("•")
                || line.startsWith("–") || line.startsWith("—") || line.startsWith("·")) {
                continue;
            }
            if (line.equals(line.toUpperCase(Locale.ROOT)) && line.length() < 40) {
                continue;
            }
            // A skills line such as "Software: Jira, Figma" is not a title. A
            // line such as "Software Engineer: Acme" still is, because the colon
            // does not follow the label directly.
            if (line.toLowerCase(Locale.ROOT).matches(
                "^(skills?|software|tools?|technologies|languages?|frameworks?|platforms?|cloud|"
                    + "databases?|certifications?|education|projects?|summary|profile|experience)\\s*:.*")) {
                continue;
            }
            families.addAll(familiesIn(line));
        }
        return families.isEmpty() ? Set.of() : Collections.unmodifiableSet(families);
    }

    /**
     * True when the posting title has a recognised family, the resume has at
     * least one, and they do not overlap. The returned label is the posting's
     * family, for the skip reason shown to the user.
     */
    public static String mismatch(String resumeText, String jobTitle) {
        Set<Family> job = familiesIn(jobTitle);
        Set<Family> resume = resumeFamilies(resumeText);
        if (job.isEmpty() || resume.isEmpty()) {
            return null;
        }
        for (Family family : job) {
            if (resume.contains(family)) {
                return null;
            }
        }
        return labels(job);
    }

    public static String labels(Set<Family> families) {
        StringJoiner joiner = new StringJoiner(" / ");
        families.stream().sorted().forEach(family -> joiner.add(label(family)));
        return joiner.toString();
    }

    public static String label(Family family) {
        return family.name().toLowerCase(Locale.ROOT);
    }

    private static boolean hasAny(String haystack, String... needles) {
        for (String needle : needles) {
            if (haystack.contains(needle)) {
                return true;
            }
        }
        return false;
    }
}
