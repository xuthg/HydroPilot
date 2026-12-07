/*
 * Event identifying an evaluated run for subsequent experience processing.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor.experience;

import lombok.Getter;

@Getter
public class AgentRunEvaluatedEvent {
    private final String runId;
    public AgentRunEvaluatedEvent(String runId) { this.runId = runId; }
}
