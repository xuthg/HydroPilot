/*
 * Asynchronously invokes execution-quality evaluation after a run-completion event.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor.evaluator;

import cn.codeluo.swcbs.aigc.service.AgentRunEvaluatorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class AgentRunCompletedListener {
    private final AgentRunEvaluatorService agentRunEvaluator;
    @Async
    @EventListener
    public void handle(AgentRunCompletedEvent event) {
        try { agentRunEvaluator.evaluate(event.getRunId()); }
        catch (Exception e) { log.error("AgentRunCompletedEvent handle failed, runId={}", event.getRunId(), e); }
    }
}
