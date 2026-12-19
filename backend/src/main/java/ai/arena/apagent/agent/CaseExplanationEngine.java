package ai.arena.apagent.agent;

import ai.arena.apagent.cases.InvoiceCase;

public interface CaseExplanationEngine {
    AgentStatusResponse status();

    AgentRun explain(InvoiceCase invoiceCase, String actor);
}
