package com.example.Jark.agent.llm;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.example.Jark.agent.llm.dto.ModelDiagnosis;
import com.example.Jark.entity.Hypothesis;
import com.example.Jark.evidence.model.EvidenceItem;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Deterministic contradiction checks over multi-model hypotheses. Pure code —
 * no LLM is involved, so a finding here is a fact about what the models said,
 * not a judgement. Findings are written to the investigation trace and handed
 * to the reviewer as leads; they never change a verdict by themselves.
 * Agreement between models is still not proof — only deterministic evidence
 * collected through read-only tools moves a hypothesis forward.
 *
 * <p>Three checks, all based on exact strings (file basenames, {@code Class#method}
 * symbols, {@code @Annotation} tokens) so results are reproducible:
 * <ul>
 *   <li>{@code MUTUALLY_EXCLUSIVE_CLAIMS} — two hypotheses cite the same location
 *       but one claims an annotation is missing while the other claims it is
 *       present or wrong. At most one can be right.</li>
 *   <li>{@code LOCATION_CONTRADICTED_BY_EVIDENCE} — a hypothesis claims a root
 *       cause at a location that collected evidence (or another model's own
 *       available evidence) states was not found.</li>
 *   <li>{@code SELF_CONTRADICTORY_HYPOTHESIS} — one diagnosis contradicts its
 *       own available evidence about the same annotation token.</li>
 * </ul>
 */
@Component
public class HypothesisContradictionChecker {

    /** One code-caught contradiction, surfaced in the trace and review context. */
    public record ContradictionFinding(
            String checkId,
            /** HIGH: at most one of the claims can be true. MEDIUM: needs a check. */
            String severity,
            List<String> hypothesisKeys,
            String description) {
    }

    private static final Pattern ABSENT_BEFORE = Pattern.compile(
            "(?i)\\b(missing|absent|without|lacks?|no)\\b[^.;]{0,50}(@[A-Za-z][A-Za-z0-9_]*)");
    private static final Pattern ABSENT_AFTER = Pattern.compile(
            "(?i)(@[A-Za-z][A-Za-z0-9_]*)[^.;]{0,50}\\b(is missing|is absent|not present|not applied)\\b");
    private static final Pattern WRONG_BEFORE = Pattern.compile(
            "(?i)\\b(wrong|incorrect|misconfigured|invalid)\\b[^.;]{0,50}(@[A-Za-z][A-Za-z0-9_]*)");
    // Token followed in the same clause by a wrong-word or a (non-negated)
    // presence word: "@PreAuthorize ... has the wrong role",
    // "@PreAuthorize is present". The (?<!not ) guard keeps
    // "@PreAuthorize is not present" out of the present set.
    private static final Pattern WRONG_AFTER = Pattern.compile(
            "(?i)(@[A-Za-z][A-Za-z0-9_]*)[^.;]{0,60}\\b(wrong|incorrect|misconfigured|invalid"
                    + "|(?<!not )present|(?<!not )exists)\\b");
    private static final Pattern NOT_FOUND = Pattern.compile(
            "(?i)\\b(not found|does not exist|doesn't exist|no such (file|method|class|symbol|annotation))\\b");
    // A negation before the token ("No @PreAuthorize ... is present") flips a
    // presence claim into an absence claim; such matches must not count as
    // "present or wrong".
    private static final Pattern NEGATION_BEFORE_TOKEN = Pattern.compile(
            "(?i)\\b(no|not|missing|absent|without|lacks?|never)\\b");

    private final ObjectMapper objectMapper;

    public HypothesisContradictionChecker(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Runs all checks. Never throws for malformed hypothesis data — bad input is skipped. */
    public List<ContradictionFinding> check(List<Hypothesis> hypotheses, List<EvidenceItem> evidence) {
        List<ContradictionFinding> findings = new ArrayList<>();
        if (hypotheses == null || hypotheses.isEmpty()) {
            return findings;
        }
        List<ParsedHypothesis> parsed = hypotheses.stream()
                .map(h -> new ParsedHypothesis(h, diagnosisOf(h)))
                .filter(p -> p.diagnosis() != null)
                .toList();
        findings.addAll(mutuallyExclusiveClaims(parsed));
        findings.addAll(locationsContradictedByEvidence(parsed, evidence));
        findings.addAll(selfContradictions(parsed));
        return findings;
    }

    private record ParsedHypothesis(Hypothesis hypothesis, ModelDiagnosis diagnosis) {
    }

    private ModelDiagnosis diagnosisOf(Hypothesis hypothesis) {
        try {
            return hypothesis.getDiagnosis() == null ? null
                    : objectMapper.convertValue(hypothesis.getDiagnosis(), ModelDiagnosis.class);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private List<ContradictionFinding> mutuallyExclusiveClaims(List<ParsedHypothesis> parsed) {
        List<ContradictionFinding> findings = new ArrayList<>();
        for (int i = 0; i < parsed.size(); i++) {
            for (int j = i + 1; j < parsed.size(); j++) {
                ParsedHypothesis first = parsed.get(i);
                ParsedHypothesis second = parsed.get(j);
                Set<String> shared = new HashSet<>(locationsOf(first.diagnosis()));
                shared.retainAll(locationsOf(second.diagnosis()));
                if (shared.isEmpty()) {
                    continue;
                }
                Set<String> clash = new HashSet<>(absentTokens(first.diagnosis().rootCause()));
                clash.retainAll(wrongTokens(second.diagnosis().rootCause()));
                Set<String> reverse = new HashSet<>(wrongTokens(first.diagnosis().rootCause()));
                reverse.retainAll(absentTokens(second.diagnosis().rootCause()));
                clash.addAll(reverse);
                if (!clash.isEmpty()) {
                    findings.add(new ContradictionFinding(
                            "MUTUALLY_EXCLUSIVE_CLAIMS", "HIGH",
                            List.of(first.hypothesis().getHypothesisKey(),
                                    second.hypothesis().getHypothesisKey()),
                            "Hypotheses disagree about " + clash + " at shared location(s) " + shared
                                    + ": one claims it is missing, the other claims it is present "
                                    + "or wrong. At most one can be right."));
                }
            }
        }
        return findings;
    }

    private List<ContradictionFinding> locationsContradictedByEvidence(
            List<ParsedHypothesis> parsed, List<EvidenceItem> evidence) {
        List<ContradictionFinding> findings = new ArrayList<>();
        List<String> collected = new ArrayList<>();
        if (evidence != null) {
            evidence.stream()
                    .map(EvidenceItem::content)
                    .filter(content -> content != null)
                    .forEach(collected::add);
        }
        for (ParsedHypothesis current : parsed) {
            // A hypothesis is checked against collected evidence plus the OTHER
            // models' available evidence — never its own (that is the
            // self-contradiction check below).
            List<String> pool = new ArrayList<>(collected);
            for (ParsedHypothesis other : parsed) {
                if (other != current && other.diagnosis().availableEvidence() != null) {
                    other.diagnosis().availableEvidence().stream()
                            .filter(text -> text != null)
                            .forEach(pool::add);
                }
            }
            for (String location : locationsOf(current.diagnosis())) {
                String locationLower = location.toLowerCase(Locale.ROOT);
                for (String text : pool) {
                    String lower = text.toLowerCase(Locale.ROOT);
                    if (lower.contains(locationLower) && NOT_FOUND.matcher(lower).find()) {
                        findings.add(new ContradictionFinding(
                                "LOCATION_CONTRADICTED_BY_EVIDENCE", "MEDIUM",
                                List.of(current.hypothesis().getHypothesisKey()),
                                "Hypothesis claims a root cause at '" + location
                                        + "', but evidence states it was not found: \""
                                        + snippet(text) + "\""));
                        break;
                    }
                }
            }
        }
        return findings;
    }

    private List<ContradictionFinding> selfContradictions(List<ParsedHypothesis> parsed) {
        List<ContradictionFinding> findings = new ArrayList<>();
        for (ParsedHypothesis current : parsed) {
            ModelDiagnosis diagnosis = current.diagnosis();
            String ownEvidence = diagnosis.availableEvidence() == null ? ""
                    : String.join(" ", diagnosis.availableEvidence().stream()
                            .filter(text -> text != null).toList());
            Set<String> clash = new HashSet<>(absentTokens(diagnosis.rootCause()));
            clash.retainAll(wrongTokens(ownEvidence));
            Set<String> reverse = new HashSet<>(wrongTokens(diagnosis.rootCause()));
            reverse.retainAll(absentTokens(ownEvidence));
            clash.addAll(reverse);
            if (!clash.isEmpty()) {
                findings.add(new ContradictionFinding(
                        "SELF_CONTRADICTORY_HYPOTHESIS", "MEDIUM",
                        List.of(current.hypothesis().getHypothesisKey()),
                        "Hypothesis contradicts its own evidence about " + clash
                                + ": the root cause and the available evidence cannot both be true."));
            }
        }
        return findings;
    }

    /**
     * Normalized locations from {@code filesAndSymbols}: file basenames and
     * {@code Class#method} symbols, lowercased, so different path prefixes and
     * fully-qualified class names still match.
     */
    private static Set<String> locationsOf(ModelDiagnosis diagnosis) {
        Set<String> locations = new HashSet<>();
        if (diagnosis.filesAndSymbols() == null) {
            return locations;
        }
        for (String entry : diagnosis.filesAndSymbols()) {
            if (entry == null || entry.isBlank()) {
                continue;
            }
            String normalized = entry.strip().toLowerCase(Locale.ROOT);
            String file = normalized.contains("/")
                    ? normalized.substring(normalized.lastIndexOf('/') + 1) : normalized;
            locations.add(file);
            if (file.endsWith(".java")) {
                locations.add(file.substring(0, file.length() - ".java".length()));
            }
            if (normalized.contains("#")) {
                int hash = normalized.indexOf('#');
                String classPart = normalized.substring(0, hash);
                String simpleClass = classPart.contains(".")
                        ? classPart.substring(classPart.lastIndexOf('.') + 1) : classPart;
                locations.add(simpleClass + normalized.substring(hash));
                locations.add(simpleClass);
            }
        }
        return locations;
    }

    /** Annotation tokens a text claims are missing/absent (lowercased). */
    private static Set<String> absentTokens(String text) {
        Set<String> tokens = new HashSet<>();
        if (text == null || text.isBlank()) {
            return tokens;
        }
        Matcher beforeMatcher = ABSENT_BEFORE.matcher(text);
        while (beforeMatcher.find()) {
            tokens.add(beforeMatcher.group(2).toLowerCase(Locale.ROOT));
        }
        Matcher afterMatcher = ABSENT_AFTER.matcher(text);
        while (afterMatcher.find()) {
            tokens.add(afterMatcher.group(1).toLowerCase(Locale.ROOT));
        }
        return tokens;
    }

    /** Annotation tokens a text claims are present but wrong (lowercased). */
    private static Set<String> wrongTokens(String text) {
        Set<String> tokens = new HashSet<>();
        if (text == null || text.isBlank()) {
            return tokens;
        }
        Matcher beforeMatcher = WRONG_BEFORE.matcher(text);
        while (beforeMatcher.find()) {
            if (!hasNegationBefore(text, beforeMatcher.start(2))) {
                tokens.add(beforeMatcher.group(2).toLowerCase(Locale.ROOT));
            }
        }
        Matcher afterMatcher = WRONG_AFTER.matcher(text);
        while (afterMatcher.find()) {
            if (!hasNegationBefore(text, afterMatcher.start(1))) {
                tokens.add(afterMatcher.group(1).toLowerCase(Locale.ROOT));
            }
        }
        return tokens;
    }

    /**
     * True when a negation word appears in the same clause before the given
     * position — e.g. "No @PreAuthorize ... is present" is an absence claim,
     * not a presence claim.
     */
    private static boolean hasNegationBefore(String text, int position) {
        int clauseStart = Math.max(text.lastIndexOf('.', position - 1),
                text.lastIndexOf(';', position - 1)) + 1;
        if (clauseStart < 0 || clauseStart >= position) {
            return false;
        }
        return NEGATION_BEFORE_TOKEN.matcher(text.substring(clauseStart, position)).find();
    }

    private static String snippet(String text) {
        String singleLine = text.replaceAll("\\s+", " ").strip();
        return singleLine.substring(0, Math.min(singleLine.length(), 160));
    }
}
