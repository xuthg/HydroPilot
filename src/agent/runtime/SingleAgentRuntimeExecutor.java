/*
 * Loads the bound domain resources, composes the system policy and retrieved experience, executes the agent, and publishes run-completion events.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import cn.codeluo.swcbs.aigc.constant.AgentOutputMode;
import cn.codeluo.swcbs.aigc.constant.AgentTypeEnum;
import cn.codeluo.swcbs.aigc.dto.*;
import cn.codeluo.swcbs.aigc.entity.*;
import cn.codeluo.swcbs.aigc.mapper.AiSkillsFileMapper;
import cn.codeluo.swcbs.aigc.service.*;
import cn.codeluo.swcbs.aigc.support.executor.evaluator.AgentRunCompletedEvent;
import cn.codeluo.swcbs.aigc.support.provider.ChatMemoryAdvisorProvider;
import cn.codeluo.swcbs.aigc.support.provider.ModelProvider;
import cn.codeluo.swcbs.common.core.constant.enums.YesNoEnum;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ArrayUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.TokenStream;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.tool.ToolExecution;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.skills.Skill;
import dev.langchain4j.skills.SkillResource;
import dev.langchain4j.skills.Skills;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SingleAgentRuntimeExecutor {

    private final ModelProvider modelProvider;

    private final AiAgentSingleService aiAgentSingleService;

    private final AiBusinessLibraryService aiBusinessLibraryService;

    private final AiDataService aiDataService;

    private final AiDatasetService aiDatasetService;

    private final AiSkillsService aiSkillsService;

    private final ChatMemoryAdvisorProvider chatMemoryProvider;

    private final AiSkillsFileMapper aiSkillsFileMapper;

    private final AiModelLibraryService aiModelLibraryService;

    private final AiKnowledgeGraphService aiKnowledgeGraphService;

    private final SingleAgentToolProviderFactory
            singleAgentToolProviderFactory;

    private final AgentRunRecorderService agentRunRecorder;

    private final AgentToolExecutionListener
            agentToolExecutionListener;

    private final ApplicationEventPublisher
            applicationEventPublisher;

    private final ExperienceEmbeddingService
            experienceEmbeddingService;

    private final AiAgentExperienceService
            aiAgentExperienceService;

    public CompletableFuture<AgentRuntimeResultDTO> runAsync(
            SingleAgentRuntimeRequestDTO request
    ) {

        CompletableFuture<AgentRuntimeResultDTO> future =
                new CompletableFuture<>();

        RuntimeBootstrap bootstrap = null;

        try {

            validateRequest(request);

            AgentOutputMode outputMode =
                    resolveOutputMode(request);

            if (!outputMode.useStreamingModel()) {

                throw new IllegalArgumentException(
"非流式单智能体执行请调用runBlocking()"
                );
            }

            bootstrap =
                    startRuntime(request);

            PreparedSingleAgentRuntime runtime =
                    prepareRuntime(
                            request,
                            bootstrap,
                            outputMode
                    );

            executeStreaming(
                    runtime,
                    future
            );

        } catch (Throwable error) {

            if (bootstrap != null) {

                failAndPublish(
                        bootstrap.getRunId(),
"",
                        error
                );
            }

            future.complete(
                    buildFailureResult(
                            bootstrap == null
                                    ? null
                                    : bootstrap.getRunId(),
"",
                            error
                    )
            );
        }

        return future;
    }

    public AgentRuntimeResultDTO runBlocking(
            SingleAgentRuntimeRequestDTO request
    ) {

        RuntimeBootstrap bootstrap = null;

        try {

            validateRequest(request);

            AgentOutputMode outputMode =
                    resolveOutputMode(request);

            if (outputMode.useStreamingModel()) {
                throw new IllegalArgumentException(
"FULL_STREAM模式请调用runAsync()"
                );
            }

            if (request.isEnableMemory()) {
                throw new IllegalArgumentException(
"该次对话不允许开启对话记忆"
                );
            }

            bootstrap = startRuntime(request);

            PreparedSingleAgentRuntime runtime =
                    prepareRuntime(
                            request,
                            bootstrap,
                            outputMode
                    );

            return executeBlocking(runtime);

        } catch (Throwable error) {

            if (bootstrap != null) {
                failAndPublish(
                        bootstrap.getRunId(),
"",
                        error
                );
            }

            return buildFailureResult(
                    bootstrap == null
                            ? null
                            : bootstrap.getRunId(),
"",
                    error
            );
        }
    }

    private void validateRequest(
            SingleAgentRuntimeRequestDTO request
    ) {

        if (request == null) {

            throw new IllegalArgumentException(
"单智能体运行请求不能为空"
            );
        }

        if (request.getChatMessage() == null) {

            throw new IllegalArgumentException(
"chatMessage不能为空"
            );
        }

        if (StrUtil.isBlank(
                request.getSingleAgentId()
        )) {

            throw new IllegalArgumentException(
"singleAgentId不能为空"
            );
        }

        if (StrUtil.isBlank(
                request.getChatMessage().getContent()
        )) {

            throw new IllegalArgumentException(
"智能体任务内容不能为空"
            );
        }
    }

    private AgentOutputMode resolveOutputMode(
            SingleAgentRuntimeRequestDTO request
    ) {

        return Optional.ofNullable(
                        request.getOutputMode()
                )
                .orElse(
                        AgentOutputMode.FULL_STREAM
                );
    }

    private RuntimeBootstrap startRuntime(
            SingleAgentRuntimeRequestDTO request
    ) {

        ChatMessageDTO chatMessageDTO =
                request.getChatMessage();

        AiAgentSingleEntity agent =
                aiAgentSingleService.getById(
                        request.getSingleAgentId()
                );

        if (agent == null) {

            throw new IllegalArgumentException(
"未找到单智能体配置："
                            + request.getSingleAgentId()
            );
        }

        String runId =
                agentRunRecorder.startRun(
                        chatMessageDTO,
                        String.valueOf(agent.getSingleAgentId()),
                        AgentTypeEnum.SINGLE,
                        request.getParentRunId()
                );

        return RuntimeBootstrap.builder()
                .chatMessage(chatMessageDTO)
                .agent(agent)
                .runId(runId)
                .build();
    }

    /** Load bound resources and construct the agent-specific tool context. */
    private PreparedSingleAgentRuntime prepareRuntime(
            SingleAgentRuntimeRequestDTO request,
            RuntimeBootstrap bootstrap,
            AgentOutputMode outputMode
    ) {

        ChatMessageDTO chatMessageDTO =
                bootstrap.getChatMessage();

        AiAgentSingleEntity agent =
                bootstrap.getAgent();

        String runId =
                bootstrap.getRunId();

        List<AiBusinessLibrary> businessLibraries =
                loadBusinessLibraries(agent);

        AiDataEntity dataEntity =
                loadDataEntity(agent);

        List<AiDatasetEntity> knowledgeDataset =
                loadKnowledgeDataset(agent);

        List<AiSkillsEntity> skills =
                loadSkills(agent);

        Skills agentSkills =
                buildAgentSkills(skills);

        List<AiModelLibrary> models =
                loadModels(agent);

        AiKnowledgeGraphCanvasEntity waterNetGraph =
                loadWaterNetGraph(agent);

        List<AiModelLibrary> allModels =
                aiModelLibraryService.list();

        AgentExperienceContextDTO experienceContextDTO =
                loadExperienceContext(
                        agent,
                        chatMessageDTO
                );

        if (experienceContextDTO != null
                && experienceContextDTO.getExperienceId() != null) {

            agentRunRecorder.updateExperience(
                    runId,
                    experienceContextDTO.getExperienceId()
            );
        }

        AgentToolRuntimeContextDTO toolRuntimeContext =
                AgentToolRuntimeContextDTO.builder()

                        .runId(runId)

                        .parentRunId(
                                request.getParentRunId()
                        )

                        .agentId(
                                String.valueOf(
                                        agent.getSingleAgentId()
                                )
                        )

                        .agentType(
                                AgentTypeEnum.SINGLE
                        )

                        .agentName(
                                StrUtil.blankToDefault(
                                        request.getRuntimeAgentName(),
                                        agent.getName()
                                )
                        )

                        .outputMode(outputMode)

                        .runtimeEventConsumer(
                                request.getRuntimeEventConsumer()
                        )

                        .build();

        SingleAgentRuntimeContext context =
                SingleAgentRuntimeContext.builder()

                        .toolRuntimeContext(
                                toolRuntimeContext
                        )

                        .chatMessage(
                                chatMessageDTO
                        )

                        .agent(agent)

                        .dataEntity(dataEntity)

                        .knowledgeDataset(
                                knowledgeDataset
                        )

                        .businessLibraries(
                                businessLibraries
                        )

                        .skills(skills)

                        .agentSkills(
                                agentSkills
                        )

                        .models(models)

                        .allModels(allModels)

                        .waterNetGraph(
                                waterNetGraph
                        )

                        .experienceContextDTO(
                                experienceContextDTO
                        )

                        .build();

        ToolProvider toolProvider =
                singleAgentToolProviderFactory.build(
                        context
                );

        String systemPrompt =
                buildSystemPrompt(
                        context
                );

        return PreparedSingleAgentRuntime.builder()

                .request(request)

                .chatMessage(
                        chatMessageDTO
                )

                .agent(agent)

                .runId(runId)

                .outputMode(
                        outputMode
                )

                .toolRuntimeContext(
                        toolRuntimeContext
                )

                .toolProvider(
                        toolProvider
                )

                .systemPrompt(
                        systemPrompt
                )

                .build();
    }

    private void executeStreaming(
            PreparedSingleAgentRuntime runtime,
            CompletableFuture<AgentRuntimeResultDTO> future
    ) {

        ChatMessageDTO chatMessageDTO =
                runtime.getChatMessage();

        StreamingChatModel streamingChatModel =
                modelProvider.getAiStreamAssistant(
                                chatMessageDTO.getModelName()
                        )
                        .getKey();

        TokenStream tokenStream =
                buildStreamingTokenStream(
                        runtime,
                        streamingChatModel
                );

        StringBuilder content = new StringBuilder();

        tokenStream

                .onPartialResponse(message -> {

                    content.append(message);
                    emitAnswerEvent(runtime, message);
                })

                .onCompleteResponse(chatResponse -> {

                    String finalAnswer =
                            content.toString();

                    completeAndPublish(
                            runtime.getRunId(),
                            finalAnswer
                    );

                    future.complete(
                            AgentRuntimeResultDTO.builder()

                                    .runId(
                                            runtime.getRunId()
                                    )

                                    .answer(
                                            finalAnswer
                                    )

                                    .success(true)

                                    .build()
                    );
                })

                .onError(error -> {

                    String partialAnswer =
                            content.toString();

                    failAndPublish(
                            runtime.getRunId(),
                            partialAnswer,
                            error
                    );

                    future.complete(
                            buildFailureResult(
                                    runtime.getRunId(),
                                    partialAnswer,
                                    error
                            )
                    );
                })

                .start();
    }

    private TokenStream buildStreamingTokenStream(
            PreparedSingleAgentRuntime runtime,
            StreamingChatModel streamingChatModel
    ) {

        SingleAgentRuntimeRequestDTO request =
                runtime.getRequest();

        ChatMessageDTO chatMessageDTO =
                runtime.getChatMessage();

        if (request.isEnableMemory()) {

            AiServices<AiStreamAssistantService> builder =
                    configureCommonAiService(
                            AiServices.builder(
                                            AiStreamAssistantService.class
                                    )
                                    .streamingChatModel(
                                            streamingChatModel
                                    ),
                            runtime
                    );

            builder.chatMemoryProvider(
                    chatMemoryProvider
            );

            AiStreamAssistantService assistantService =
                    builder.build();

            String memoryId =
                    StrUtil.blankToDefault(
                            request.getMemoryId(),
                            chatMessageDTO.getConversationId()
                    );

            return assistantService.chatTokenStream(
                    memoryId,
                    chatMessageDTO.getContent()
            );
        }

        AiServices<AiNoMemoryAssistantService> builder =
                configureCommonAiService(
                        AiServices.builder(
                                        AiNoMemoryAssistantService.class
                                )
                                .streamingChatModel(
                                        streamingChatModel
                                ),
                        runtime
                );

        AiNoMemoryAssistantService assistantService =
                builder.build();

        return assistantService.chatTokenStream(
                chatMessageDTO.getContent()
        );
    }

    private AgentRuntimeResultDTO executeBlocking(
            PreparedSingleAgentRuntime runtime
    ) {

        String answer = "";

        try {

            ChatModel chatModel =
                    modelProvider.getAiNoMemoryAssistant(
                                    runtime.getChatMessage()
                                            .getModelName()
                            )
                            .getKey();

            answer = callBlockingAssistant(
                    runtime,
                    chatModel
            );

            completeAndPublish(
                    runtime.getRunId(),
                    answer
            );

            return AgentRuntimeResultDTO.builder()

                    .runId(
                            runtime.getRunId()
                    )

                    .answer(answer)

                    .success(true)

                    .build();

        } catch (Throwable error) {

            failAndPublish(
                    runtime.getRunId(),
                    answer,
                    error
            );

            return buildFailureResult(
                    runtime.getRunId(),
                    answer,
                    error
            );
        }
    }

    private String callBlockingAssistant(
            PreparedSingleAgentRuntime runtime,
            ChatModel chatModel
    ) {

        AiServices<AiNoMemoryAssistantService> builder =
                configureCommonAiService(
                        AiServices.builder(
                                        AiNoMemoryAssistantService.class
                                )
                                .chatModel(chatModel),
                        runtime
                );

        AiNoMemoryAssistantService assistantService = builder.build();

        return StrUtil.nullToEmpty(
                assistantService.chat(
                        runtime.getChatMessage()
                                .getContent()
                )
        );
    }

    /** Attach the policy, category-level tool provider and execution-trace callbacks. */
    private <T> AiServices<T> configureCommonAiService(
            AiServices<T> builder,
            PreparedSingleAgentRuntime runtime
    ) {

        return builder

                .systemMessageProvider(
                        memoryId ->
                                runtime.getSystemPrompt()
                )

                .toolProvider(
                        runtime.getToolProvider()
                )

                .beforeToolExecution(
                        beforeToolExecution ->

                                agentToolExecutionListener.onToolStart(
                                        runtime.getToolRuntimeContext(),
                                        beforeToolExecution.request()
                                )
                )

                .afterToolExecution(
                        toolExecution ->

                                handleToolExecutionCompleted(
                                        runtime,
                                        toolExecution
                                )
                );
    }

    private void handleToolExecutionCompleted(
            PreparedSingleAgentRuntime runtime,
            ToolExecution toolExecution
    ) {

        if (toolExecution == null) {
            return;
        }

        Long durationMs =
                toolExecution.duration() == null
                        ? null
                        : toolExecution.duration()
                        .toMillis();

        agentToolExecutionListener.onToolEnd(
                runtime.getToolRuntimeContext(),
                toolExecution.request(),
                toolExecution.result(),
                toolExecution.hasFailed(),
                durationMs
        );
    }

    private void emitAnswerEvent(
            PreparedSingleAgentRuntime runtime,
            String message
    ) {

        if (runtime == null
                || StrUtil.isEmpty(message)) {

            return;
        }

        AgentOutputMode outputMode =
                runtime.getOutputMode();

        if (outputMode == null
                || !outputMode.emitAnswer()) {

            return;
        }

        Consumer<AiMessageResultDTO> consumer =
                runtime.getRequest()
                        .getRuntimeEventConsumer();

        if (consumer == null) {
            return;
        }

        consumer.accept(
                new AiMessageResultDTO(message)
        );
    }

    private void completeAndPublish(
            String runId,
            String finalAnswer
    ) {

        agentRunRecorder.completeRun(
                runId,
                StrUtil.nullToEmpty(finalAnswer)
        );

        applicationEventPublisher.publishEvent(
                new AgentRunCompletedEvent(
                        runId
                )
        );
    }

    private void failAndPublish(
            String runId,
            String partialAnswer,
            Throwable error
    ) {

        if (StrUtil.isBlank(runId)) {
            return;
        }

        agentRunRecorder.failRun(
                runId,
                StrUtil.nullToEmpty(partialAnswer),
                error
        );

        applicationEventPublisher.publishEvent(
                new AgentRunCompletedEvent(
                        runId
                )
        );
    }

    private AgentRuntimeResultDTO buildFailureResult(
            String runId,
            String partialAnswer,
            Throwable error
    ) {

        return AgentRuntimeResultDTO.builder()

                .runId(runId)

                .answer(
                        StrUtil.nullToEmpty(
                                partialAnswer
                        )
                )

                .success(false)

                .error(error)

                .build();
    }

    private List<AiBusinessLibrary> loadBusinessLibraries(
            AiAgentSingleEntity agent
    ) {

        String[] businessIds =
                agent.getBusinessIds();

        if (ArrayUtil.isEmpty(businessIds)) {
            return Collections.emptyList();
        }

        return aiBusinessLibraryService.list(
                Wrappers.<AiBusinessLibrary>lambdaQuery()
                        .in(
                                AiBusinessLibrary::getId,
                                Arrays.asList(businessIds)
                        )
        );
    }

    private AiDataEntity loadDataEntity(
            AiAgentSingleEntity agent
    ) {

        Long dataBaseId =
                agent.getDataBaseId();

        if (dataBaseId == null) {
            return null;
        }

        return aiDataService.getById(
                dataBaseId
        );
    }

    private List<AiModelLibrary> loadModels(
            AiAgentSingleEntity agent
    ) {

        String[] modelIds =
                agent.getModelIds();

        if (ArrayUtil.isEmpty(modelIds)) {
            return List.of();
        }

        return aiModelLibraryService.list(
                Wrappers.<AiModelLibrary>lambdaQuery()
                        .in(
                                AiModelLibrary::getId,
                                Arrays.asList(modelIds)
                        )
        );
    }

    private AiKnowledgeGraphCanvasEntity loadWaterNetGraph(
            AiAgentSingleEntity agent
    ) {

        Long graphId =
                agent.getWaterNetId();

        if (graphId == null) {
            return null;
        }

        return aiKnowledgeGraphService.getById(
                graphId
        );
    }

    private List<AiDatasetEntity> loadKnowledgeDataset(
            AiAgentSingleEntity agent
    ) {

        String[] knowledgeIds =
                agent.getKnowledgeId();

        if (ArrayUtil.isEmpty(knowledgeIds)) {
            return Collections.emptyList();
        }

        return aiDatasetService.list(
                Wrappers.<AiDatasetEntity>lambdaQuery()
                        .in(
                                AiDatasetEntity::getId,
                                Arrays.asList(knowledgeIds)
                        )
        );
    }

    private List<AiSkillsEntity> loadSkills(
            AiAgentSingleEntity agent
    ) {

        Long skillId =
                agent.getSkillId();

        if (skillId == null) {
            return Collections.emptyList();
        }

        return aiSkillsService.list(
                Wrappers.<AiSkillsEntity>lambdaQuery()
                        .eq(
                                AiSkillsEntity::getSkillEnabled,
                                YesNoEnum.YES.getCode()
                        )
                        .eq(
                                AiSkillsEntity::getSkillId,
                                skillId
                        )
        );
    }

    /** Choose the configured Skill-based policy or the default platform rules. */
    private String buildSystemPrompt(
            SingleAgentRuntimeContext context
    ) {

        AiAgentSingleEntity agent =
                context.getAgent();

        boolean hasSkills =
                context.getAgentSkills() != null
                        && CollUtil.isNotEmpty(
                        context.getSkills()
                )
                        && StrUtil.isNotBlank(
                        context.getSkills()
                                .get(0)
                                .getSkillContent()
                );

        String originalPrompt;

        if (hasSkills) {
            originalPrompt = buildSkillOnlySystemPrompt(context, agent);
        } else {
            originalPrompt = buildDefaultSystemPrompt(context, agent);
        }
        return originalPrompt;
    }

    private String buildSkillOnlySystemPrompt(
            SingleAgentRuntimeContext context,
            AiAgentSingleEntity agent
    ) {

        StringBuilder prompt =
                new StringBuilder();

        prompt.append(
"你是一个水利行业智能体。\n\n"
        );

        prompt.append(
"## 智能体身份\n"
        );

        prompt.append("名称：")
                .append(
                        StrUtil.blankToDefault(
                                agent.getName(),
"未命名智能体"
                        )
                )
                .append("\n");

        if (StrUtil.isNotBlank(
                agent.getDescription()
        )) {

            prompt.append("描述：")
                    .append(
                            agent.getDescription()
                    )
                    .append("\n");
        }

        appendCurrentTime(prompt);

        prompt.append(
"\n## Skill 执行规则\n"
        );

        prompt.append(
"当前智能体已绑定 Skill。\n"
        );

        prompt.append(
"Skill 是本智能体的最高优先级业务执行规则。\n"
        );

        prompt.append(
"你必须严格遵循 Skill 中的角色、流程、工具选择规则、约束、禁止事项和输出要求。\n"
        );

        prompt.append(
"Skill 规定的工具调用、查询和业务内容必须遵守。\n"
        );

        prompt.append(
"不要使用与 Skill 冲突的默认执行流程。\n\n"
        );

        prompt.append(
                context.getSkills()
                        .get(0)
                        .getSkillContent()
        ).append("\n");

        appendExperienceContext(
                prompt,
                context.getExperienceContextDTO()
        );

        prompt.append(
"\n## 最小默认规则\n"
        );

        prompt.append(
"1. 请使用中文回答。\n"
        );

        prompt.append(
"2. 不要编造工具、数据库、模型或知识库没有返回的数据。\n"
        );

        prompt.append(
"3. 如果依据不足，应明确说明缺少哪些数据、知识、模型结果或业务条件。\n"
        );

        prompt.append(
"4. 不要默认展示工具参数、字段名、schema、mapping、data_key、result_key、input_key、model_output_key 或 JSON 结构。\n"
        );

        prompt.append(
"5. 具体工具能力、模型清单和调用参数以工具描述为准，不要在系统提示中臆测。\n"
        );

        return prompt.toString();
    }

    private String buildDefaultSystemPrompt(
            SingleAgentRuntimeContext context,
            AiAgentSingleEntity agent
    ) {

        StringBuilder prompt =
                new StringBuilder();

        prompt.append(
"你是一个水利行业智能体。\n\n"
        );

        prompt.append(
"## 智能体身份\n"
        );

        prompt.append("名称：")
                .append(
                        StrUtil.blankToDefault(
                                agent.getName(),
"未命名智能体"
                        )
                )
                .append("\n");

        if (StrUtil.isNotBlank(
                agent.getDescription()
        )) {

            prompt.append("描述：")
                    .append(
                            agent.getDescription()
                    )
                    .append("\n");
        }

        appendCurrentTime(prompt);

        prompt.append(
"\n## 通用执行原则\n"
        );

        prompt.append(
"1. 先理解用户的真实业务目标，再决定是否需要调用工具。\n"
        );

        prompt.append(
"2. 不要无意义调用所有工具；只调用完成当前任务所必需的工具。\n"
        );

        prompt.append(
"3. 如果任务涉及多个步骤，应先输出简短的处理计划，然后立即继续执行，不要等待用户确认。\n"
        );

        prompt.append(
"4. 处理计划只说明执行路径，不展开内部推理，不展示字段名、key、schema、mapping、JSON、代码参数等技术细节，不作为最终答案。\n"
        );

        prompt.append(
"5. 如果工具结果与原计划不一致、数据不足或执行失败，可以调整计划并继续执行。\n"
        );

        prompt.append(
"6. 禁止只输出处理计划后停止；复杂任务必须继续调用合适工具执行。\n"
        );

        prompt.append(
"\n## 工具结果使用原则\n"
        );

        prompt.append(
"1. 工具返回的 data_key、result_key、input_key 表示数据已由平台保存，可作为后续工具输入。\n"
        );

        prompt.append(
"2. 不能假设你已经看到 key 对应的完整数据；应优先依据工具返回的 summary、schema、analysis 或模型结果摘要回答。\n"
        );

        prompt.append(
"3. 如果需要对 key 对应数据继续分析、展示或作为模型输入，应调用相应工具继续处理。\n"
        );

        prompt.append(
"4. 不要编造数据库、知识库、模型或工具没有返回的数据。\n"
        );

        prompt.append(
"5. 如果依据不足，应明确说明缺少哪些数据、知识、模型结果或业务条件。\n"
        );

        prompt.append(
"\n## 模型与数据协同原则\n"
        );

        prompt.append(
"1. 对预测、评估、仿真、风险研判等任务，应判断是否需要专业模型参与。\n"
        );

        prompt.append(
"2. 如果需要模型，应先确认模型输入要求，再决定需要补充哪些数据或上游模型结果。\n"
        );

        prompt.append(
"3. 多模型任务中，你负责判断模型串联、并联或对比的业务顺序；字段提取和结构适配应优先交给平台工具完成。\n"
        );

        prompt.append(
"4. 应优先复用已有工具结果，不要重复查询相同数据或重复构建相同模型输入。\n"
        );

        appendExperienceContext(
                prompt,
                context.getExperienceContextDTO()
        );

        prompt.append(
"\n说明：具体工具能力、模型清单和调用参数以工具描述为准，不要在系统提示中臆测。\n"
        );

        prompt.append(
"\n## 输出要求\n"
        );

        prompt.append(
"1. 请使用中文回答，结构清晰。\n"
        );

        prompt.append(
"2. 最终回答应尽量给出业务结论、关键依据、建议和缺失信息，不要默认展示工具参数、字段名、schema、mapping、data_key、result_key、input_key、model_output_key 或 JSON 结构。\n"
        );

        prompt.append(
"3. 涉及研判类问题时，优先按“结论、依据、建议、缺失信息”组织。\n"
        );

        prompt.append(
"4. 涉及工具调用结果时，应明确说明关键依据来自哪个工具结果，但不要展示模型的具体参数细节。\n"
        );

        prompt.append(
"5. 如果结果存在不确定性，应说明不确定性的来源。\n"
        );

        return prompt.toString();
    }

    private void appendCurrentTime(
            StringBuilder prompt
    ) {

        prompt.append(
"\n## 当前时间\n"
        );

        prompt.append(
"当前系统时间："
        );

        prompt.append(
                java.time.ZonedDateTime.now(
                                java.time.ZoneId.of(
"Asia/Shanghai"
                                )
                        )
                        .format(
                                java.time.format.DateTimeFormatter
                                        .ofPattern(
"yyyy-MM-dd HH:mm:ss"
                                        )
                        )
        );

        prompt.append("\n");

        prompt.append(
"涉及今天、昨天、本月、最近、未来等相对时间表达时，必须基于当前系统时间理解。\n"
        );
    }

    private void appendExperienceContext(
            StringBuilder prompt,
            AgentExperienceContextDTO experienceContextDTO
    ) {

        if (experienceContextDTO == null
                || StrUtil.isBlank(
                experienceContextDTO
                        .getExperienceContext()
        )) {

            return;
        }

        prompt.append(
                experienceContextDTO
                        .getExperienceContext()
        );
    }

    private Skills buildAgentSkills(
            List<AiSkillsEntity> skillEntities
    ) {

        if (CollUtil.isEmpty(skillEntities)) {
            return null;
        }

        List<Long> skillIds =
                skillEntities.stream()

                        .map(
                                AiSkillsEntity::getSkillId
                        )

                        .filter(
                                Objects::nonNull
                        )

                        .toList();

        if (CollUtil.isEmpty(skillIds)) {
            return null;
        }

        Map<Long, List<AiSkillsFileEntity>>
                filesBySkillId =

                aiSkillsFileMapper.selectList(

                                Wrappers.<AiSkillsFileEntity>lambdaQuery()

                                        .in(
                                                AiSkillsFileEntity::getSkillId,
                                                skillIds
                                        )
                        )

                        .stream()

                        .collect(
                                Collectors.groupingBy(
                                        AiSkillsFileEntity::getSkillId
                                )
                        );

        List<Skill> skills =
                skillEntities.stream()

                        .map(entity ->

                                toSkill(
                                        entity,
                                        filesBySkillId.getOrDefault(
                                                entity.getSkillId(),
                                                List.of()
                                        )
                                )
                        )

                        .toList();

        return Skills.from(skills);
    }

    private Skill toSkill(
            AiSkillsEntity entity,
            List<AiSkillsFileEntity> fileEntities
    ) {

        List<SkillResource> resources =
                fileEntities.stream()

                        .filter(file ->
                                StrUtil.isNotBlank(
                                        file.getFilePath()
                                )
                        )

                        .<SkillResource>map(file ->

                                SkillResource.builder()

                                        .relativePath(
                                                file.getFilePath()
                                        )

                                        .content(
                                                StrUtil.nullToEmpty(
                                                        file.getFileContent()
                                                )
                                        )

                                        .build()
                        )

                        .toList();

        return Skill.builder()

                .name(
                        StrUtil.blankToDefault(
                                entity.getName(),
"skill_" + entity.getSkillId()
                        )
                )

                .description(
                        StrUtil.nullToEmpty(
                                entity.getDescription()
                        )
                )

                .content(
                        StrUtil.nullToEmpty(
                                entity.getSkillContent()
                        )
                )

                .resources(resources)

                .build();
    }

    /** Recall up to three candidates at a minimum score of 0.85 and select the first returned match. */
    private AgentExperienceContextDTO loadExperienceContext(
            AiAgentSingleEntity agent,
            ChatMessageDTO chatMessageDTO
    ) {

        if (!YesNoEnum.YES.getCode()
                .equals(
                        agent.getEnableExperience()
                )) {

            return AgentExperienceContextDTO.builder()
                    .build();
        }

        if (chatMessageDTO == null
                || StrUtil.isBlank(
                chatMessageDTO.getContent()
        )) {

            return AgentExperienceContextDTO.builder()
                    .build();
        }

        List<ExperienceRecallDTO> recalls =
                experienceEmbeddingService.recall(

                        chatMessageDTO.getContent(),

                        String.valueOf(
                                agent.getSingleAgentId()
                        ),

                        3,

                        0.85D
                );

        if (CollUtil.isEmpty(recalls)) {

            return AgentExperienceContextDTO.builder()
                    .build();
        }

        ExperienceRecallDTO selected =
                recalls.get(0);

        if (selected == null
                || selected.getExperienceId() == null) {

            return AgentExperienceContextDTO.builder()
                    .build();
        }

        AiAgentExperienceEntity experience =
                aiAgentExperienceService.getById(
                        selected.getExperienceId()
                );

        if (experience == null) {

            return AgentExperienceContextDTO.builder()
                    .build();
        }

        return AgentExperienceContextDTO.builder()

                .experienceId(
                        experience.getId()
                )

                .experienceContext(
                        buildExperienceContext(
                                experience
                        )
                )

                .build();
    }

    private String buildExperienceContext(
            AiAgentExperienceEntity experience
    ) {

        if (experience == null
                || StrUtil.isBlank(
                experience.getExtractedJson()
        )) {

            return "";
        }

        StringBuilder builder =
                new StringBuilder();

        builder.append(
"\n## 历史执行经验\n"
        );

        builder.append(
"以下经验来自当前智能体历史成功执行记录，请作为执行参考；"
        );

        builder.append(
"如果当前任务与经验存在差异，可以根据实际情况进行合理调整。\n"
        );

        builder.append("\n---\n");

        builder.append(
                experience.getExtractedJson()
        );

        builder.append("\n");

        return builder.toString();
    }

    @Getter
    @Builder
    private static class RuntimeBootstrap {

        private ChatMessageDTO chatMessage;

        private AiAgentSingleEntity agent;

        private String runId;
    }

    @Getter
    @Builder
    private static class PreparedSingleAgentRuntime {

        private SingleAgentRuntimeRequestDTO request;

        private ChatMessageDTO chatMessage;

        private AiAgentSingleEntity agent;

        private String runId;

        private AgentOutputMode outputMode;

        private AgentToolRuntimeContextDTO
                toolRuntimeContext;

        private ToolProvider toolProvider;

        private String systemPrompt;
    }
}
