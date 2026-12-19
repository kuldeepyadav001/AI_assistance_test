package ai.arena.apagent.cases;

import java.math.BigDecimal;
import java.time.Instant;

/** Snapshot of the synthetic rule/catalog inputs used when the case was first evaluated. */
public record TriageMetadata(
        String ruleVersion,
        String catalogVersion,
        Instant evaluatedAt,
        BigDecimal priceTolerance,
        String priceToleranceSource
) {
}
