/*
 * Records the ordinary agent run lifecycle, ordered tool traces, redundant-call fingerprints, execution statistics, and experience usage.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.service.impl;

import cn.codeluo.swcbs.aigc.constant.AgentRunStatusEnum;
import cn.codeluo.swcbs.aigc.constant.AgentTypeEnum;
import cn.codeluo.swcbs.aigc.dto.AgentRunTraceDTO;
import cn.codeluo.swcbs.aigc.dto.ChatMessageDTO;
import cn.codeluo.swcbs.aigc.entity.AiAgentRunEntity;
import cn.codeluo.swcbs.aigc.service.AgentRunRecorderService;
import cn.codeluo.swcbs.aigc.service.AiAgentRunService;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.SecureUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AgentRunRecorderImpl implements AgentRunRecorderService {

    private final AiAgentRunService aiAgentRunService;

    private final ObjectMapper objectMapper;

    private final Map<String, List<AgentRunTraceDTO>> traceMap =
            new ConcurrentHashMap<>();

    private final Map<String, AtomicInteger> stepIndexMap =
            new ConcurrentHashMap<>();

    private final Map<String, RunRecordContext> runRecordContextMap =
            new ConcurrentHashMap<>();

    private record RunRecordContext(
            Long agentRunId,
            LocalDateTime startTime
    ) {
    }
    @Override
    public String startRun(ChatMessageDTO chatMessageDTO, String agentId, AgentTypeEnum agentType, String parentRunId) {

        validateStartRunParameters(
                chatMessageDTO,
                agentId,
                agentType
        );

        String runId = buildRunId(
                chatMessageDTO,
                parentRunId
        );

        LocalDateTime now = LocalDateTime.now();

        AiAgentRunEntity run = new AiAgentRunEntity();

        run.setRunId(runId);

        run.setParentRunId(
                StrUtil.blankToDefault(
                        parentRunId,
                        null
                )
        );

        run.setAgentId(agentId);
        run.setAgentType(agentType.getCode());

        run.setConversationId(
                chatMessageDTO.getConversationId()
        );

        run.setUserQuestion(
                chatMessageDTO.getContent()
        );

        run.setModelName(
                chatMessageDTO.getModelName()
        );

        run.setStatus(
                AgentRunStatusEnum.RUNNING.getCode()
        );

        run.setTraceJson("[]");

        run.setToolCallCount(0);
        run.setToolSuccessCount(0);
        run.setToolFailedCount(0);

        run.setStartTime(now);

        if (!aiAgentRunService.save(run) || run.getId() == null) {
            throw new IllegalStateException("智能体运行记录创建失败，runId=" + runId);
        }

        runRecordContextMap.put(
                runId,
                new RunRecordContext(
                        run.getId(),
                        run.getStartTime()
                )
        );

        traceMap.put(
                runId,
                new CopyOnWriteArrayList<>()
        );

        stepIndexMap.put(
                runId,
                new AtomicInteger(0)
        );

        return runId;
    }

    @Override
    public void recordToolStart(
            String runId,
            ToolExecutionRequest request
    ) {

        if (StrUtil.isBlank(runId)
                || request == null) {

            return;
        }

        List<AgentRunTraceDTO> traces =
                traceMap.get(runId);

        AtomicInteger index =
                stepIndexMap.get(runId);

        if (traces == null || index == null) {

            log.warn(
"Agent run trace cache not found, runId={}, toolName={}",
                    runId,
                    request.name()
            );

            return;
        }

        AgentRunTraceDTO trace =
                AgentRunTraceDTO.builder()

                        .index(
                                index.incrementAndGet()
                        )

                        .toolId(
                                request.id()
                        )

                        .toolName(
                                request.name()
                        )

                        .args(
                                request.arguments()
                        )

                        .status(
                                AgentRunStatusEnum.RUNNING.getCode()
                        )

                        .startTime(
                                LocalDateTime.now()
                        )

                        .redundant(false)

                        .build();

        traces.add(trace);

        flushTrace(runId);
    }

    @Override
    public void recordToolEnd(
            String runId,
            ToolExecutionRequest request,
            String result,
            boolean failed,
            Long durationMs
    ) {

        if (StrUtil.isBlank(runId)
                || request == null) {

            return;
        }

        List<AgentRunTraceDTO> traces =
                traceMap.get(runId);

        if (traces == null) {

            log.warn(
"Agent run trace cache not found, runId={}, toolName={}",
                    runId,
                    request.name()
            );

            return;
        }

        AgentRunTraceDTO trace =
                findToolTrace(
                        traces,
                        request
                );

        if (trace == null) {

            AtomicInteger index =
                    stepIndexMap.computeIfAbsent(
                            runId,
                            key -> new AtomicInteger(
                                    traces.size()
                            )
                    );

            trace = AgentRunTraceDTO.builder()

                    .index(
                            index.incrementAndGet()
                    )

                    .toolId(
                            request.id()
                    )

                    .toolName(
                            request.name()
                    )

                    .args(
                            request.arguments()
                    )

                    .startTime(
                            LocalDateTime.now()
                    )

                    .redundant(false)

                    .build();

            traces.add(trace);
        }

        trace.setStatus(
                failed
                        ? AgentRunStatusEnum.ERROR.getCode()
                        : AgentRunStatusEnum.SUCCESS.getCode()
        );

        trace.setResult(result);
        trace.setDurationMs(durationMs);
        trace.setEndTime(LocalDateTime.now());

        if (failed) {
            trace.setErrorMessage(result);
        } else {
            trace.setErrorMessage(null);
        }

        markRedundantCalls(traces);

        flushTrace(runId);
    }

    @Override
    public void completeRun(
            String runId,
            String finalAnswer
    ) {

        finishRun(
                runId,
                AgentRunStatusEnum.SUCCESS,
                finalAnswer,
                null
        );
    }

    @Override
    public void failRun(
            String runId,
            String partialAnswer,
            Throwable error
    ) {

        finishRun(
                runId,
                AgentRunStatusEnum.ERROR,
                partialAnswer,
                error
        );
    }

    @Override
    public void updateExperience(
            String runId,
            Long experienceId
    ) {

        if (StrUtil.isBlank(runId)
                || experienceId == null) {

            return;
        }

        RunRecordContext context = runRecordContextMap.get(runId);

        if (context == null) {
            return;
        }

        AiAgentRunEntity run = new AiAgentRunEntity();
        run.setId(context.agentRunId());
        run.setUsedExperience(true);
        run.setExperienceId(experienceId);

        aiAgentRunService.updateById(run);
    }

    /** Persist final status, answer, elapsed time, counters and trace, then release the run cache. */
    private void finishRun(
            String runId,
            AgentRunStatusEnum status,
            String finalAnswer,
            Throwable error
    ) {

        if (StrUtil.isBlank(runId)) {
            return;
        }

        RunRecordContext context = runRecordContextMap.get(runId);

        if (context == null) {

            log.warn(
"Agent run context not found when finishing, runId={}",
                    runId
            );

            return;
        }

        synchronized (context) {

            if (runRecordContextMap.get(runId) != context) {
                return;
            }

            AiAgentRunEntity run = new AiAgentRunEntity();
            run.setId(context.agentRunId());

            LocalDateTime now = LocalDateTime.now();

            List<AgentRunTraceDTO> traces =
                    traceMap.getOrDefault(
                            runId,
                            List.of()
                    );

            run.setFinalAnswer(
                    StrUtil.nullToEmpty(finalAnswer)
            );

            run.setStatus(
                    status.getCode()
            );

            run.setEndTime(now);

            run.setDurationMs(
                    context.startTime() == null
                            ? null
                            : Duration.between(
                            context.startTime(),
                            now
                    ).toMillis()
            );

            run.setToolCallCount(
                    traces.size()
            );

            run.setToolSuccessCount(
                    countTraceStatus(
                            traces,
                            AgentRunStatusEnum.SUCCESS
                    )
            );

            run.setToolFailedCount(
                    countTraceStatus(
                            traces,
                            AgentRunStatusEnum.ERROR
                    )
            );

            run.setTraceJson(
                    toJson(traces)
            );

            run.setErrorMessage(
                    error == null
                            ? null
                            : StrUtil.blankToDefault(
                            error.getMessage(),
                            error.getClass().getSimpleName()
                    )
            );

            if (!aiAgentRunService.updateById(run)) {
                throw new IllegalStateException("智能体运行记录更新失败，runId=" + runId);
            }

            clearRuntimeCache(runId);
        }
    }

    private void flushTrace(
            String runId
    ) {

        if (StrUtil.isBlank(runId)) {
            return;
        }

        RunRecordContext context = runRecordContextMap.get(runId);

        if (context == null) {
            return;
        }

        List<AgentRunTraceDTO> traces =
                traceMap.getOrDefault(
                        runId,
                        List.of()
                );

        AiAgentRunEntity run = new AiAgentRunEntity();

        run.setId(context.agentRunId());
        run.setTraceJson(toJson(traces));
        run.setToolCallCount(traces.size());
        run.setToolSuccessCount(
                countTraceStatus(traces, AgentRunStatusEnum.SUCCESS)
        );
        run.setToolFailedCount(
                countTraceStatus(traces, AgentRunStatusEnum.ERROR)
        );

        aiAgentRunService.updateById(run);
    }

    private AgentRunTraceDTO findToolTrace(
            List<AgentRunTraceDTO> traces,
            ToolExecutionRequest request
    ) {

        if (CollUtil.isEmpty(traces)
                || request == null) {

            return null;
        }

        if (StrUtil.isNotBlank(request.id())) {

            AgentRunTraceDTO byToolId =
                    traces.stream()

                            .filter(item ->
                                    Objects.equals(
                                            item.getToolId(),
                                            request.id()
                                    )
                            )

                            .findFirst()

                            .orElse(null);

            if (byToolId != null) {
                return byToolId;
            }
        }

        return traces.stream()

                .filter(item ->
                        Objects.equals(
                                item.getToolName(),
                                request.name()
                        )
                )

                .filter(item ->
                        Objects.equals(
                                item.getStatus(),
                                AgentRunStatusEnum.RUNNING.getCode()
                        )
                )

                .max(
                        Comparator.comparing(
                                AgentRunTraceDTO::getIndex
                        )
                )

                .orElse(null);
    }

    private int countTraceStatus(
            List<AgentRunTraceDTO> traces,
            AgentRunStatusEnum status
    ) {

        if (CollUtil.isEmpty(traces)) {
            return 0;
        }

        return (int) traces.stream()

                .filter(item ->
                        Objects.equals(
                                item.getStatus(),
                                status.getCode()
                        )
                )

                .count();
    }

    /** Group successful calls by fingerprint; only later calls in a group are marked redundant. */
    private void markRedundantCalls(
            List<AgentRunTraceDTO> traces
    ) {

        if (CollUtil.isEmpty(traces)) {
            return;
        }

        traces.forEach(
                item -> item.setRedundant(false)
        );

        Map<String, List<AgentRunTraceDTO>> grouped =
                traces.stream()

                        .filter(item ->
                                Objects.equals(
                                        item.getStatus(),
                                        AgentRunStatusEnum.SUCCESS.getCode()
                                )
                        )

                        .collect(
                                Collectors.groupingBy(
                                        item -> buildToolCallFingerprint(
                                                item.getToolName(),
                                                item.getArgs()
                                        )
                                )
                        );

        for (List<AgentRunTraceDTO> group
                : grouped.values()) {

            if (group.size() <= 1) {
                continue;
            }

            group.sort(
                    Comparator.comparing(
                            AgentRunTraceDTO::getIndex
                    )
            );

            for (int i = 1; i < group.size(); i++) {
                group.get(i).setRedundant(true);
            }
        }
    }

    /** Hash the tool name and normalized argument JSON using the original MD5 fingerprint. */
    private String buildToolCallFingerprint(
            String toolName,
            String argsJson
    ) {

        Map<String, Object> args =
                parseArgs(argsJson);

        String normalizedArgs =
                toStableJson(args);

        return SecureUtil.md5(
                StrUtil.nullToEmpty(toolName)
                        + "::"
                        + normalizedArgs
        );
    }

    private Map<String, Object> parseArgs(
            String argsJson
    ) {

        if (StrUtil.isBlank(argsJson)) {
            return Collections.emptyMap();
        }

        try {

            return objectMapper.readValue(
                    argsJson,
                    new TypeReference<Map<String, Object>>() {
                    }
            );

        } catch (Exception error) {

            return Map.of(
"_raw",
                    argsJson
            );
        }
    }

    /** Sort top-level argument keys; nested structures are not recursively canonicalized. */
    private String toStableJson(
            Map<String, Object> args
    ) {

        try {

            return objectMapper.writeValueAsString(
                    new TreeMap<>(args)
            );

        } catch (Exception error) {

            return String.valueOf(args);
        }
    }

    private String toJson(
            Object value
    ) {

        try {

            return objectMapper.writeValueAsString(
                    value
            );

        } catch (Exception error) {

            log.warn(
"Agent run trace serialize failed",
                    error
            );

            return "[]";
        }
    }

    private void validateStartRunParameters(
            ChatMessageDTO chatMessageDTO,
            String agentId,
            AgentTypeEnum agentType
    ) {

        if (chatMessageDTO == null) {

            throw new IllegalArgumentException(
"chatMessageDTO不能为空"
            );
        }

        if (StrUtil.isBlank(agentId)) {

            throw new IllegalArgumentException(
"agentId不能为空"
            );
        }

        if (agentType == null) {

            throw new IllegalArgumentException(
"agentType不能为空"
            );
        }
    }

    private String buildRunId(
            ChatMessageDTO chatMessageDTO,
            String parentRunId
    ) {

        if (StrUtil.isNotBlank(parentRunId)) {

            return IdUtil.getSnowflakeNextIdStr();
        }

        Object messageKey =
                chatMessageDTO.getMessageKey();

        if (messageKey != null) {

            String messageRunId =
                    String.valueOf(messageKey);

            if (StrUtil.isNotBlank(messageRunId)
                    && !"null".equalsIgnoreCase(messageRunId)) {

                return messageRunId;
            }
        }

        return IdUtil.getSnowflakeNextIdStr();
    }

    private void clearRuntimeCache(
            String runId
    ) {

        if (StrUtil.isBlank(runId)) {
            return;
        }

        traceMap.remove(runId);
        stepIndexMap.remove(runId);

        runRecordContextMap.remove(runId);
    }

}
