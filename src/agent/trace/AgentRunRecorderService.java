package cn.codeluo.swcbs.aigc.service;

import cn.codeluo.swcbs.aigc.constant.AgentTypeEnum;
import cn.codeluo.swcbs.aigc.dto.ChatMessageDTO;
import dev.langchain4j.agent.tool.ToolExecutionRequest;

public interface AgentRunRecorderService {
    String startRun(ChatMessageDTO chatMessageDTO, String agentId, AgentTypeEnum agentType, String parentRunId);
    void recordToolStart(String runId, ToolExecutionRequest request);
    void recordToolEnd(String runId, ToolExecutionRequest request, String result, boolean failed, Long durationMs);
    void completeRun(String runId, String finalAnswer);
    void failRun(String runId, String partialAnswer, Throwable error);
    void updateExperience(String runId, Long experienceId);
}
