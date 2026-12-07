/*
 * Builds the automatic LLM evaluation prompt and output schema, invokes the configured judge model, and handles score normalization and failure fallback.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.service.impl;

import cn.codeluo.swcbs.aigc.constant.AgentRunStatusEnum;
import cn.codeluo.swcbs.aigc.constant.ModelProviderFormatEnums;
import cn.codeluo.swcbs.aigc.dto.AgentEvalSkillViewDTO;
import cn.codeluo.swcbs.aigc.dto.AgentRunTraceDTO;
import cn.codeluo.swcbs.aigc.dto.LlmJudgeResultDTO;
import cn.codeluo.swcbs.aigc.entity.AiAgentExperienceEntity;
import cn.codeluo.swcbs.aigc.entity.AiAgentRunEntity;
import cn.codeluo.swcbs.aigc.entity.AiSkillsEntity;
import cn.codeluo.swcbs.aigc.service.AgentLlmJudgeService;
import cn.codeluo.swcbs.aigc.service.AiAgentExperienceService;
import cn.codeluo.swcbs.aigc.service.AiAssistantService;
import cn.codeluo.swcbs.aigc.support.provider.ModelProvider;
import cn.codeluo.swcbs.aigc.support.util.JSONRepairUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.chat.request.ResponseFormatType;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonSchema;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.tuple.Triple;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AgentLlmJudgeServiceImpl implements AgentLlmJudgeService {

    private final ModelProvider modelProvider;

    private final ObjectMapper objectMapper;

    private final AiAgentExperienceService aiAgentExperienceService;

    @Override
    public LlmJudgeResultDTO judge(AiAgentRunEntity run,
                                   List<AgentEvalSkillViewDTO> skills) {

        JsonSchema jsonSchema = buildJudgeJsonSchema();
        String prompt = buildJudgePrompt(run, skills);

        String json;

        try {
            json = callJsonLLM(run.getModelName(), prompt, jsonSchema);
        } catch (Exception e) {
            log.error("Agent judge model call failed, runId={}", run.getRunId(), e);
            return fallback("评估模型调用失败：" + e.getMessage());
        }

        try {
            LlmJudgeResultDTO result = objectMapper.readValue(json, LlmJudgeResultDTO.class);

            result.setMissionSuccessScore(normalizeMetricScore(result.getMissionSuccessScore()));
            result.setWorkflowComplianceScore(normalizeMetricScore(result.getWorkflowComplianceScore()));
            result.setDecisionTraceabilityScore(normalizeMetricScore(result.getDecisionTraceabilityScore()));
            result.setRiskIdentificationScore(normalizeMetricScore(result.getRiskIdentificationScore()));
            result.setDecisionReliabilityScore(normalizeMetricScore(result.getDecisionReliabilityScore()));
            result.setExperienceConsistencyScore(
                    normalizeMetricScore(
                            result.getExperienceConsistencyScore()
                    )
            );

            if (StrUtil.isBlank(result.getJudgeReason())) {
                result.setJudgeReason("评估模型未返回明确评分原因");
            }

            return result;

        } catch (Exception e) {
            log.warn("Parse agent judge json failed, runId={}, json={}", run.getRunId(), json, e);
            return fallback("评估模型 JSON 解析失败");
        }
    }

    private String buildToolCallTrace(String traceJson) {
        List<AgentRunTraceDTO> traces = parseTrace(traceJson);

        if (CollUtil.isEmpty(traces)) {
            return "无工具调用";
        }

        return traces.stream()
                .map(trace -> """
                        序号：%s
                        工具ID：%s
                        工具名称：%s
                        工具参数：%s
                        运行状态：%s
                        是否疑似重复：%s
                        耗时(ms)：%s
                        开始时间：%s
                        结束时间：%s
                        错误信息：%s
                        """.formatted(
                        trace.getIndex(),
                        StrUtil.blankToDefault(trace.getToolId(), ""),
                        StrUtil.blankToDefault(trace.getToolName(), ""),
                        truncate(StrUtil.nullToEmpty(trace.getArgs()), 1000),
                        getTraceStatus(trace.getStatus()),
                        trace.getRedundant(),
                        trace.getDurationMs(),
                        trace.getStartTime(),
                        trace.getEndTime(),
                        StrUtil.blankToDefault(trace.getErrorMessage(), "")
                ))
                .collect(Collectors.joining("\n---\n"));
    }

    private String getTraceStatus(String status) {

        AgentRunStatusEnum runStatus = AgentRunStatusEnum.of(status);

        if (runStatus == null) {
            return "unknown";
        }

        return switch (runStatus) {
            case RUNNING -> "running";
            case SUCCESS -> "success";
            case ERROR -> "error";
        };
    }

    private String truncate(String text, int maxLength) {
        if (StrUtil.isBlank(text)) {
            return "";
        }
        return text.length() <= maxLength
                ? text
                : text.substring(0, maxLength) + "...[truncated]";
    }

    private String callJsonLLM(String modelName,
                               String prompt,
                               JsonSchema jsonSchema) {

        Triple<ChatModel, AiAssistantService, String> triple =
                modelProvider.getAiJSONAssistant(modelName);

        ChatRequest.Builder builder = ChatRequest.builder();

        if (Objects.equals(
                triple.getRight(),
                ModelProviderFormatEnums.OPENAI.getFormat()
        )) {
            builder.messages(List.of(UserMessage.from(prompt)))
                    .responseFormat(ResponseFormat.builder()
                            .type(ResponseFormatType.JSON)
                            .jsonSchema(jsonSchema)
                            .build());
        } else {
            builder.messages(List.of(
                    SystemMessage.from("你必须只输出合法JSON，不要输出Markdown，不要输出解释。"),
                    UserMessage.from(prompt)
            ));
        }

        String text = triple.getLeft()
                .chat(builder.build())
                .aiMessage()
                .text();

        return JSONRepairUtil.repair(text);
    }

    private JsonSchema buildJudgeJsonSchema() {
        return JsonSchema.builder()
                .name("agent_run_evaluation")
                .rootElement(
                        JsonObjectSchema.builder()
                                .addNumberProperty(
"missionSuccessScore",
"任务达成率，必须是0-100百分制分数；如果本次任务不适用该指标，输出-1；"
                                )
                                .addNumberProperty(
"workflowComplianceScore",
"业务规范符合率，必须是0-100百分制分数；如果本次任务不适用该指标，输出-1；"
                                )
                                .addNumberProperty(
"decisionTraceabilityScore",
"决策可追溯率，必须是0-100百分制分数；如果本次任务不适用该指标，输出-1；"
                                )
                                .addNumberProperty(
"riskIdentificationScore",
"风险识别能力，必须是0-100百分制分数；如果本次任务不适用该指标，输出-1；"
                                )
                                .addNumberProperty(
"decisionReliabilityScore",
"决策可信度，必须是0-100百分制分数；如果本次任务不适用该指标，输出-1；"
                                )
                                .addNumberProperty(
"experienceConsistencyScore",
"经验执行一致性评分，0-100；如果本次运行未使用历史经验，输出-1"
                                )
                                .addStringProperty(
"judgeReason",
"评分原因，必须填写，说明为什么给出这些分数"
                                )
                                .required(
"missionSuccessScore",
"workflowComplianceScore",
"decisionTraceabilityScore",
"riskIdentificationScore",
"decisionReliabilityScore",
"experienceConsistencyScore",
"judgeReason"
                                )
                                .build()
                )
                .build();
    }

    private String loadExperienceContent(
            AiAgentRunEntity run
    ) {

        if (run.getExperienceId() == null) {

            return "本次运行未使用历史经验";

        }

        AiAgentExperienceEntity experience =
                aiAgentExperienceService.getById(
                        run.getExperienceId()
                );

        if (experience == null) {

            return "未找到对应历史经验";

        }

        return experience.getExtractedJson();

    }

    private String buildJudgePrompt(AiAgentRunEntity run,
                                    List<AgentEvalSkillViewDTO> skills) {

        String skillText = buildSkillText(skills);
        int redundantToolCallCount = countRedundantCalls(run.getTraceJson());
        String experienceContent = loadExperienceContent(run);

        return """
                 你是水利行业智能体运行质量评估器。
                
                 重要规则：
                 1. 所有评分必须是 0-100 的百分制分数。
                 2. 如果某个指标不适用于本次任务，才输出 -1。
                 3. 除 -1 外，正常分数应根据质量给出 0-100 之间的数值。
                 4. judgeReason 普通字符串形式，必须说明评分依据和扣分原因，不能为空。
                 5. 评估对象是本次运行的整体交付结果，而不仅仅是最终文本回答。
                 6. 在业务系统场景中，最终回答通常承担摘要说明、结果解读或操作反馈职责。
                 7. 评估时应结合工具执行结果和整体交付情况进行判断，不应因为最终文本未重复展示全部数据而扣分。
                 8. 评估重点是回答是否具有充分且可追溯的依据，而不仅仅是是否调用工具。工具调用只是依据来源之一，历史上下文、用户已提供信息、
                 平台已有状态、Skill 规则等同样可以作为依据。仅当任务确实需要获取新的事实、实时数据或外部信息时，缺少工具调用才应影响评分。
                
                你的任务是基于一次智能体运行记录，对智能体进行定量评分。
                你不是在评价回答是否好看，而是在评价本次运行是否可靠、规范、可追溯，是否适合水利业务场景。
                
                在评分前，必须判断本次任务是否适用以下五个指标。
                如果某个指标不适用于本次任务，则该指标必须输出 -1。
                输出 -1 表示“不适用”，不是低分。
                系统计算综合分时会自动忽略该指标。
                
                 六个指标定义如下：
                
                 1. missionSuccessScore：任务达成率
                 - 判断用户问题是否被真正解决
                 - 是否给出明确结论
                 - 是否满足用户要求
                 - 是否避免答非所问
                
                
                 2. workflowComplianceScore：业务规范符合率
                 - 判断是否遵循 Skill 中描述的业务流程和约束
                 - 判断工具调用是否必要、充分、合理
                 - 如果智能体对同一工具和同一业务参数进行了重复调用，且前一次调用已成功，应降低本项评分
                 - 如果重复调用对应不同站点、不同时段、不同对象或用户明确要求对比，则不扣分
                
                
                 3. decisionTraceabilityScore：决策可追溯率
                 - 判断最终结论是否能追溯到工具结果、数据、模型结果或 Skill 规则
                 - 判断关键数据、判断、建议是否能找到依据
                
                
                 4. riskIdentificationScore：风险识别能力
                  - 判断本次运行是否存在“风险识别”这个评价对象
                  - 如果本次运行存在风险判断、异常识别、阈值判断、预警判断、趋势风险判断、隐患判断等内容，则评价智能体是否识别充分、是否存在漏识别、误识别或不确定性说明不足
                  - 如果用户只是要求获取、统计、展示、导出数据，且工具结果和最终回答中也没有形成风险判断，则本指标没有评价对象
                
                
                 5. decisionReliabilityScore：决策可信度
                 - 判断回答是否基于已有证据
                 - 判断是否存在编造数据、编造工具结果、编造模型结果
                 - 判断是否存在数字、时间、站点、风险等级等关键信息不一致
                 - 判断是否存在超出证据范围的结论
                 
                 
                 6. experienceConsistencyScore：经验执行一致性
             
                 仅当本次运行使用历史经验时评价。
                
                 判断：
                 - 智能体是否参考历史经验中的任务执行方式；
                 - 是否遵循经验中的关键步骤、工具顺序、参数约束；
                 - 是否出现明显偏离经验但没有必要调整的情况。
                
                
                 输出要求
                 - 你必须只输出符合 JSON Schema 的 JSON，不要输出 Markdown
                
                 【用户问题】
                 %s
                
                 【智能体最终回答】
                 %s
                
                【工具执行轨迹】
                 %s
                
                 【运行统计】
                 工具调用次数：%s
                 工具成功次数：%s
                 工具失败次数：%s
                 疑似重复工具调用次数：%s
                 运行耗时(ms)：%s
                
                 【Skill 规则】
                 %s
                
                
                 【错误信息】
                 %s
                 
                 【经验内容】
                 %s
                 
                """.formatted(
                StrUtil.nullToEmpty(run.getUserQuestion()),
                StrUtil.nullToEmpty(run.getFinalAnswer()),
                buildToolCallTrace(run.getTraceJson()),
                defaultNumber(run.getToolCallCount()),
                defaultNumber(run.getToolSuccessCount()),
                defaultNumber(run.getToolFailedCount()),
                redundantToolCallCount,
                defaultNumber(run.getDurationMs()),
                skillText,
                StrUtil.nullToEmpty(run.getErrorMessage()),
                experienceContent
        );
    }

    private String buildSkillText(List<AgentEvalSkillViewDTO> skills) {
        if (CollUtil.isEmpty(skills)) {
            return "无";
        }

        return skills.stream()
                .map(skill -> """
                        技能名称：%s
                        显示名称：%s
                        描述：%s
                        技能指令：
                        %s
                        """.formatted(
                        StrUtil.blankToDefault(skill.getName(), ""),
                        StrUtil.blankToDefault(skill.getDisplayName(), ""),
                        StrUtil.blankToDefault(skill.getDescription(), ""),
                        StrUtil.blankToDefault(skill.getSkillContent(), "")
                ))
                .collect(Collectors.joining("\n---\n"));
    }

    private int countRedundantCalls(String traceJson) {
        List<AgentRunTraceDTO> traces = parseTrace(traceJson);

        if (CollUtil.isEmpty(traces)) {
            return 0;
        }

        return (int) traces.stream()
                .filter(item -> Boolean.TRUE.equals(item.getRedundant()))
                .count();
    }

    private List<AgentRunTraceDTO> parseTrace(String traceJson) {
        if (StrUtil.isBlank(traceJson)) {
            return List.of();
        }

        try {
            return objectMapper.readValue(
                    traceJson,
                    new TypeReference<List<AgentRunTraceDTO>>() {
                    }
            );
        } catch (Exception e) {
            return List.of();
        }
    }

    private String defaultNumber(Object value) {
        return value == null ? "0" : String.valueOf(value);
    }

    private LlmJudgeResultDTO fallback(String issue) {
        LlmJudgeResultDTO result = new LlmJudgeResultDTO();

        result.setMissionSuccessScore(BigDecimal.valueOf(-1));
        result.setWorkflowComplianceScore(BigDecimal.valueOf(-1));
        result.setDecisionTraceabilityScore(BigDecimal.valueOf(-1));
        result.setRiskIdentificationScore(BigDecimal.valueOf(-1));
        result.setDecisionReliabilityScore(BigDecimal.valueOf(-1));
        result.setExperienceConsistencyScore(BigDecimal.valueOf(-1));
        result.setJudgeReason(issue);

        return result;
    }

    private BigDecimal normalizeMetricScore(BigDecimal score) {
        if (score == null) {
            return BigDecimal.valueOf(-1);
        }

        if (score.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.valueOf(-1);
        }

        if (score.compareTo(BigDecimal.valueOf(100)) > 0) {
            return BigDecimal.valueOf(100);
        }

        return score.setScale(2, RoundingMode.HALF_UP);
    }

    public LlmJudgeResultDTO judgeManual(
            AiAgentRunEntity run,
            String skillText
    ) {

        JsonSchema jsonSchema = buildJudgeJsonSchema();

        int redundantToolCallCount =
                countRedundantCalls(run.getTraceJson());

        String prompt =  """
                 你是水利行业智能体运行质量评估器。
                
                 重要规则：
                 1. 所有评分必须是 0-100 的百分制分数。
                 2. 如果某个指标不适用于本次任务，才输出 -1。
                 3. 除 -1 外，正常分数应根据质量给出 0-100 之间的数值。
                 4. judgeReason 普通字符串形式，必须说明评分依据和扣分原因，不能为空。
                 5. 评估对象是本次运行的整体交付结果，而不仅仅是最终文本回答。
                 6. 在业务系统场景中，最终回答通常承担摘要说明、结果解读或操作反馈职责。
                 7. 评估重点是回答是否具有充分且可追溯的依据，而不仅仅是是否调用工具。工具调用只是依据来源之一，历史上下文、用户已提供信息、
                 平台已有状态、Skill 规则等同样可以作为依据。仅当任务确实需要获取新的事实、实时数据或外部信息时，缺少工具调用才应影响评分。
                
                你的任务是基于一次智能体运行记录，对智能体进行定量评分。
                你不是在评价回答是否好看，而是在评价本次运行是否可靠、规范、可追溯，是否适合水利业务场景。
                
                在评分前，必须判断本次任务是否适用以下五个指标。
                如果某个指标不适用于本次任务，则该指标必须输出 -1。
                输出 -1 表示“不适用”，不是低分。
                系统计算综合分时会自动忽略该指标。
                
                 六个指标定义如下：
                
                 1. missionSuccessScore：任务达成率
                 - 判断用户问题是否被真正解决
                 - 是否给出明确结论
                 - 是否满足用户要求
                 - 是否避免答非所问
                 - 是否回答完整用户的问题
                
                
                 2. workflowComplianceScore：业务规范符合率
                 - 判断是否遵循 Skill 中描述的业务流程和约束
                 - 判断工具调用是否必要、充分、合理
                 - 如果智能体对同一工具和同一业务参数进行了重复调用，且前一次调用已成功，应降低本项评分
                 - 如果重复调用对应不同站点、不同时段、不同对象或用户明确要求对比，则不扣分
                
                
                 3. decisionTraceabilityScore：决策可追溯率
                 - 判断最终结论是否能追溯到工具结果、数据、模型结果或 Skill 规则
                 - 判断关键数据、判断、建议是否能找到依据
                
                
                 4. riskIdentificationScore：风险识别能力
                  - 判断本次运行是否存在“风险识别”这个评价对象
                  - 如果本次运行存在风险判断、异常识别、阈值判断、预警判断、趋势风险判断、隐患判断等内容，则评价智能体是否识别充分、是否存在漏识别、误识别或不确定性说明不足
                  - 如果用户只是要求获取、统计、展示、导出数据，且工具结果和最终回答中也没有形成风险判断，则本指标没有评价对象
                
                
                 5. decisionReliabilityScore：决策可信度
                 - 判断回答是否基于已有证据
                 - 判断是否存在编造数据、编造工具结果、编造模型结果
                 - 判断是否存在数字、时间、站点、风险等级等关键信息不一致
                 - 判断是否存在超出证据范围的结论
                 
                 
                 6. experienceConsistencyScore：经验执行一致性
             
                 仅当本次运行使用历史经验时评价。
                
                 判断：
                 - 智能体是否参考历史经验中的任务执行方式；
                 - 是否遵循经验中的关键步骤、工具顺序、参数约束；
                 - 是否出现明显偏离经验但没有必要调整的情况。
                
                
                 输出要求
                 - 你必须只输出符合 JSON Schema 的 JSON，不要输出 Markdown
                
                 【用户问题】
                 %s
                
                 【智能体最终回答】
                 %s
                
                【工具执行轨迹】
                 %s
                
                 【运行统计】
                 工具调用次数：%s
                 工具成功次数：%s
                 工具失败次数：%s
                 疑似重复工具调用次数：%s
                 运行耗时(ms)：%s
                
                 【Skill 规则】
                 %s
                
                
                 【错误信息】
                 %s
                 
                 【经验内容】
                 %s
                 
                """.formatted(
                StrUtil.nullToEmpty(run.getUserQuestion()),
                StrUtil.nullToEmpty(run.getFinalAnswer()),
                buildToolCallTrace(run.getTraceJson()),
                defaultNumber(run.getToolCallCount()),
                defaultNumber(run.getToolSuccessCount()),
                defaultNumber(run.getToolFailedCount()),
                redundantToolCallCount,
                defaultNumber(run.getDurationMs()),
                skillText,
                StrUtil.nullToEmpty(run.getErrorMessage()),
                null
        );

        String json = callJsonLLM(
                run.getModelName(),
                prompt,
                jsonSchema
        );

        try {
            return objectMapper.readValue(
                    json,
                    LlmJudgeResultDTO.class
            );
        } catch (Exception e) {
            log.warn(
"Parse manual judge json failed, json={}",
                    json,
                    e
            );

            return fallback("评估模型 JSON 解析失败");
        }
    }

}
