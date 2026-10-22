package com.jobagentic.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jobagentic.dto.EvaluationRequest;
import com.jobagentic.model.EvaluationReport;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * The two scorers must agree.
 *
 * <p>The browser scores a resume locally so the page can answer instantly and
 * without an account. The server scores it again so a saved report is stored
 * from a source the client cannot edit. Those are two implementations of one
 * spec, and if they drift the same resume gets two different scores depending on
 * which one ran — the kind of bug that is invisible until a user writes in about
 * it.
 *
 * <p>{@code tools/scoring-golden.json} is the spec's observable output, produced
 * by the TypeScript scorer (see {@code tools/generate-scoring-golden.mjs}). This
 * test replays every case through the Java scorer and requires an exact match,
 * field by field. Only two fields are excluded, because they are timestamps that
 * cannot agree by construction: {@code id} and {@code createdAt}.
 *
 * <p>When scoring is deliberately changed, regenerate the golden file from the
 * TypeScript side and then change the Java side until this passes again.
 */
class ScoringParityTest {

    /** Volatile by construction; see the class comment. */
    private static final List<String> VOLATILE = List.of("id", "createdAt");

    /**
     * One line of every report names the engine that produced it, and that
     * difference is intentional — a browser-scored report says so, a
     * server-scored report says so. Only that phrase is neutralised; the rest of
     * the line is scoring output and is compared like anything else.
     */
    private static String neutraliseAttribution(String text) {
        return text.replaceAll("(frontend|backend) run", "scorer run");
    }

    private final ObjectMapper mapper = new ObjectMapper();
    private final EvaluationService service = new EvaluationService();

    @Test
    void theJavaScorerReproducesTheTypeScriptScorerExactly() throws IOException {
        Path casesPath = Path.of("..", "tools", "scoring-cases.json");
        Path goldenPath = Path.of("..", "tools", "scoring-golden.json");

        assertTrue(Files.exists(casesPath),
            "tools/scoring-cases.json is missing; it is the shared input list");
        assertTrue(Files.exists(goldenPath),
            "tools/scoring-golden.json is missing; regenerate it with "
                + "node tools/generate-scoring-golden.mjs");

        JsonNode cases = mapper.readTree(Files.readString(casesPath)).path("cases");
        JsonNode golden = mapper.readTree(Files.readString(goldenPath)).path("cases");

        int count = cases.size();
        if (count == 0) {
            fail("No parity cases found in " + casesPath.toAbsolutePath());
        }

        List<String> problems = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            JsonNode testCase = cases.get(i);
            String name = testCase.path("name").asText("case " + i);
            JsonNode expected = golden.get(i).path("output");

            EvaluationRequest request = mapper.treeToValue(testCase.path("input"), EvaluationRequest.class);
            EvaluationReport report = service.evaluateResume(request);

            ObjectNode actual = (ObjectNode) mapper.valueToTree(report);
            ObjectNode wanted = (ObjectNode) expected;

            stripVolatile(actual);
            stripVolatile(wanted);

            String difference = firstDifference("", wanted, actual);
            if (difference != null) {
                problems.add("case \"" + name + "\": " + difference);
            }
        }

        if (!problems.isEmpty()) {
            fail("The Java scorer and the TypeScript scorer disagree.\n"
                + String.join("\n", problems)
                + "\n\nIf the change was intended, run node tools/generate-scoring-golden.mjs "
                + "and then make EvaluationService match it.");
        }
    }

    private static void stripVolatile(ObjectNode node) {
        VOLATILE.forEach(node::remove);

        JsonNode notes = node.get("notes");
        if (notes != null && notes.isArray()) {
            var normalised = node.arrayNode();
            notes.forEach(note -> normalised.add(neutraliseAttribution(note.asText())));
            node.set("notes", normalised);
        }
    }

    /**
     * The path and both values of the first leaf that differs, or null when the
     * trees are identical. A whole-tree string comparison would say "these are
     * different" and leave the reader to find the one field; this names it.
     */
    private static String firstDifference(String path, JsonNode expected, JsonNode actual) {
        if (expected == null || actual == null) {
            return path + ": expected " + expected + " but was " + actual;
        }

        if (expected.isObject() && actual.isObject()) {
            List<String> names = new ArrayList<>();
            expected.fieldNames().forEachRemaining(names::add);
            actual.fieldNames().forEachRemaining(n -> {
                if (!names.contains(n)) names.add(n);
            });

            for (String name : names) {
                String childPath = path + "/" + name;
                if (!expected.has(name)) {
                    return childPath + ": present in Java but not in the TypeScript output";
                }
                if (!actual.has(name)) {
                    return childPath + ": missing from the Java output";
                }
                String deeper = firstDifference(childPath, expected.get(name), actual.get(name));
                if (deeper != null) {
                    return deeper;
                }
            }
            return null;
        }

        if (expected.isArray() && actual.isArray()) {
            if (expected.size() != actual.size()) {
                return path + ": TypeScript produced " + expected.size()
                    + " entries, Java produced " + actual.size();
            }
            for (int i = 0; i < expected.size(); i++) {
                String deeper = firstDifference(path + "[" + i + "]", expected.get(i), actual.get(i));
                if (deeper != null) {
                    return deeper;
                }
            }
            return null;
        }

        if (expected.isNumber() && actual.isNumber()
            && expected.asDouble() == actual.asDouble()) {
            return null;
        }

        return expected.equals(actual)
            ? null
            : path + ": expected " + expected + " but was " + actual;
    }
}
