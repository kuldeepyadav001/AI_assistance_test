package ai.arena.apagent.agent.application;

import ai.arena.apagent.agent.api.AgentStatusResponse;
import ai.arena.apagent.agent.domain.AgentRun;
import ai.arena.apagent.cases.domain.InvoiceCase;

public interface CaseExplanationEngine {
    AgentStatusResponse status();

    AgentRun explain(InvoiceCase invoiceCase, String actor);
}
