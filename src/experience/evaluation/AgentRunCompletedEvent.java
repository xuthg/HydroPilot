/*
 * Event identifying a completed agent run for subsequent evaluation.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor.evaluator;

import lombok.Getter;

@Getter
public class AgentRunCompletedEvent {
    private final String runId;
    public AgentRunCompletedEvent(String runId) { this.runId = runId; }
}
