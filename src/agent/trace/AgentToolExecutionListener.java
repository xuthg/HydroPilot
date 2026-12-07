/*
 * Records the start and end of each tool invocation using the current run identifier.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import cn.codeluo.swcbs.aigc.service.AgentRunRecorderService;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AgentToolExecutionListener {
    private final AgentRunRecorderService agentRunRecorder;
    public void onToolStart(AgentToolRuntimeContextDTO context, ToolExecutionRequest request) {
        if (context == null || request == null) { return; }
        agentRunRecorder.recordToolStart(context.getRunId(), request);
    }
    public void onToolEnd(AgentToolRuntimeContextDTO context, ToolExecutionRequest request, String result, boolean failed, Long durationMs) {
        if (context == null || request == null) { return; }
        agentRunRecorder.recordToolEnd(context.getRunId(), request, result, failed, durationMs);
    }
}
