/*
 * Asynchronously invokes the experience pipeline after a run-evaluated event.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor.experience;

import cn.codeluo.swcbs.aigc.service.ExperiencePipelineService;
import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class AgentExperienceListener {
    private final ExperiencePipelineService experiencePipelineService;
    @Async
    @EventListener
    public void onAgentRunEvaluated(AgentRunEvaluatedEvent event) {
        if (event == null || StrUtil.isBlank(event.getRunId())) { return; }
        try { experiencePipelineService.handleEvaluatedRun(event.getRunId()); }
        catch (Exception e) { log.error("Agent experience pipeline failed, runId={}", event.getRunId(), e); }
    }
}
