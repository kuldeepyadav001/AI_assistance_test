package ai.arena.apagent.agent.application;

import ai.arena.apagent.agent.domain.AgentNextStep;
import ai.arena.apagent.agent.domain.ExplanationPolicy;
import ai.arena.apagent.cases.domain.CaseStatus;
import ai.arena.apagent.cases.domain.CheckOutcome;
import ai.arena.apagent.cases.domain.InvoiceCase;
import ai.arena.apagent.cases.domain.RuleCheck;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Builds the authoritative explanation and evidence list from backend-owned case results. */
public final class DeterministicCaseExplanation {
    private static final int MAX_FINDINGS = 5;
    private static final int MAX_FINDING_MESSAGE_CHARS = 180;

    private DeterministicCaseExplanation() {
    }

    public static String summaryFor(InvoiceCase invoiceCase) {
        List<RuleCheck> checks = checksOf(invoiceCase);
        long passed = count(checks, CheckOutcome.PASS);
        long needsInformation = count(checks, CheckOutcome.NEEDS_INFORMATION);
        long onHold = count(checks, CheckOutcome.ON_HOLD);

        StringBuilder summary = new StringBuilder()
                .append("Recorded case status: ").append(statusLabel(invoiceCase.status())).append(". ")
                .append("Deterministic checks: ").append(passed).append(" passed, ")
                .append(needsInformation).append(" need information, and ")
                .append(onHold).append(" on hold. ");

        appendFindings(summary, checks);
        summary.append(" Backend next step: ").append(nextStepLabel(nextStepFor(invoiceCase))).append('.');
        return summary.toString();
    }

    /** Check-only input for the optional language model; status and next step remain backend-owned. */
    public static String checksSummaryFor(InvoiceCase invoiceCase) {
        List<RuleCheck> checks = checksOf(invoiceCase);
        if (checks.isEmpty()) {
            return "No deterministic check details were recorded.";
        }
        StringBuilder summary = new StringBuilder()
                .append("Deterministic checks: ")
                .append(count(checks, CheckOutcome.PASS)).append(" passed, ")
                .append(count(checks, CheckOutcome.NEEDS_INFORMATION)).append(" need information, and ")
                .append(count(checks, CheckOutcome.ON_HOLD)).append(" on hold. ");
        appendFindings(summary, checks);
        return summary.toString();
    }

    public static List<String> evidenceReferences(InvoiceCase invoiceCase) {
        Set<String> refs = new LinkedHashSet<>();
        for (RuleCheck check : checksOf(invoiceCase)) {
            if (check.evidenceRefs() != null) {
                check.evidenceRefs().stream()
                        .filter(reference -> reference != null && !reference.isBlank())
                        .map(String::trim)
                        .forEach(refs::add);
            }
        }
        return List.copyOf(refs);
    }

    public static AgentNextStep nextStepFor(InvoiceCase invoiceCase) {
        return invoiceCase.status() == null
                ? AgentNextStep.NO_AUTOMATED_ACTION
                : ExplanationPolicy.nextStepFor(invoiceCase.status());
    }

    private static void appendFindings(StringBuilder summary, List<RuleCheck> checks) {
        List<RuleCheck> findings = checks.stream()
                .filter(check -> check.outcome() != CheckOutcome.PASS)
                .toList();
        if (findings.isEmpty()) {
            summary.append("No non-passing check was recorded.");
            return;
        }

        summary.append("Findings: ");
        int included = Math.min(MAX_FINDINGS, findings.size());
        for (int index = 0; index < included; index++) {
            if (index > 0) {
                summary.append("; ");
            }
            RuleCheck finding = findings.get(index);
            summary.append(label(finding.code())).append(" (")
                    .append(outcomeLabel(finding.outcome())).append(')');
            String message = clipped(finding.message(), MAX_FINDING_MESSAGE_CHARS);
            if (!message.isBlank()) {
                summary.append(": ").append(message);
            }
        }
        if (findings.size() > included) {
            summary.append("; ").append(findings.size() - included)
                    .append(" additional finding(s) are listed with the checks");
        }
        summary.append('.');
    }

    private static List<RuleCheck> checksOf(InvoiceCase invoiceCase) {
        return invoiceCase == null || invoiceCase.checks() == null
                ? List.of()
                : invoiceCase.checks();
    }

    private static long count(List<RuleCheck> checks, CheckOutcome outcome) {
        return checks.stream().filter(check -> check.outcome() == outcome).count();
    }

    private static String statusLabel(CaseStatus status) {
        if (status == null) {
            return "not recorded";
        }
        return switch (status) {
            case NEEDS_INFORMATION -> "Needs information";
            case ON_HOLD -> "On hold";
            case READY_FOR_REVIEW -> "Ready for review";
            case APPROVED_FOR_NEXT_STEP -> "Approved for next step";
            case RETURNED -> "Returned";
            case REJECTED -> "Rejected";
        };
    }

    private static String nextStepLabel(AgentNextStep nextStep) {
        return switch (nextStep) {
            case HUMAN_REVIEW -> "human review";
            case REQUEST_INFORMATION -> "request the missing information";
            case REVIEW_EXCEPTION -> "review the exception";
            case NO_AUTOMATED_ACTION -> "no automated action";
        };
    }

    private static String outcomeLabel(CheckOutcome outcome) {
        if (outcome == null) {
            return "outcome not recorded";
        }
        return switch (outcome) {
            case PASS -> "passed";
            case NEEDS_INFORMATION -> "needs information";
            case ON_HOLD -> "on hold";
        };
    }

    private static String label(String value) {
        return value == null || value.isBlank() ? "Unlabelled check" : value.replace('_', ' ');
    }

    private static String clipped(String value, int maxChars) {
        if (value == null) {
            return "";
        }
        String normalized = value.replaceAll("\\s+", " ").trim();
        return normalized.length() <= maxChars ? normalized : normalized.substring(0, maxChars - 3) + "...";
    }
}
