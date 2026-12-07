/*
 * Uses a structured LLM response to identify reusable execution experience and normalize task patterns and execution strategies.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor.experience;

import cn.codeluo.swcbs.aigc.constant.ModelProviderFormatEnums;
import cn.codeluo.swcbs.aigc.dto.*;
import cn.codeluo.swcbs.aigc.entity.AiAgentRunEntity;

import cn.codeluo.swcbs.aigc.support.provider.ModelProvider;
import cn.codeluo.swcbs.aigc.support.util.JSONRepairUtil;
import cn.hutool.core.collection.CollUtil;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.chat.request.ResponseFormatType;
import dev.langchain4j.model.chat.request.json.JsonArraySchema;
import dev.langchain4j.model.chat.request.json.JsonBooleanSchema;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonSchema;
import dev.langchain4j.model.chat.request.json.JsonStringSchema;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.tuple.Triple;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class LlmExperienceExtractor implements ExperienceExtractor {

    private final ModelProvider modelProvider;
    private final ObjectMapper objectMapper;

    @Override
    public ExperienceExtractResultDTO extract(AiAgentRunEntity run) {
        if (run == null) {
            return null;
        }

        String prompt = buildPrompt(run);
        JsonSchema jsonSchema = buildJsonSchema();

        String json;

        try {
            json = callJsonLLM(
                    run.getModelName(),
                    prompt,
                    jsonSchema
            );
        } catch (Exception e) {
            log.error(
"Experience extract model call failed, runId={}",
                    run.getRunId(),
                    e
            );
            return null;
        }

        try {
            LlmExperienceExtractResponseDTO response =
                    parseResponse(json);

            return convertToExperienceResult(response);

        } catch (Exception e) {
            log.warn(
"Parse experience extract json failed, runId={}, json={}",
                    run.getRunId(),
                    json,
                    e
            );
            return null;
        }
    }

    private LlmExperienceExtractResponseDTO parseResponse(String json) {
        try {
            JsonNode rootNode = objectMapper.readTree(json);

            if (!(rootNode instanceof ObjectNode root)) {
                throw new IllegalArgumentException(
"经验抽取结果不是JSON对象"
                );
            }

            normalizeTaskPattern(root);

            normalizeCapabilityChain(root);

            normalizeToolParameterGuidelines(root);

            normalizeConstraints(root);

            normalizeAntiPatterns(root);

            normalizeApplicabilityConditions(root);

            return objectMapper.treeToValue(
                    root,
                    LlmExperienceExtractResponseDTO.class
            );

        } catch (Exception e) {
            throw new IllegalStateException(
"解析经验抽取结果失败",
                    e
            );
        }
    }

    private void normalizeConstraints(
            ObjectNode root
    ) {

        JsonNode node =
                root.get("constraints");

        root.set(
"constraints",
                normalizeStringArray(node)
        );
    }

    private ArrayNode normalizeStringArray(
            JsonNode node
    ) {

        ArrayNode array =
                objectMapper.createArrayNode();

        if (node == null || node.isNull()) {
            return array;
        }

        if (node.isArray()) {

            for (JsonNode item : node) {

                if (item.isTextual()
                        && StrUtil.isNotBlank(
                        item.asText()
                )) {

                    array.add(
                            StrUtil.trim(
                                    item.asText()
                            )
                    );
                }
            }

            return array;
        }

        if (node.isTextual()) {

            String text =
                    StrUtil.trim(
                            node.asText()
                    );

            if (StrUtil.isBlank(text)) {
                return array;
            }

            String[] items =
                    text.split(
"[；;，,]"
                    );

            for (String item : items) {

                if (StrUtil.isNotBlank(item)) {

                    array.add(
                            StrUtil.trim(item)
                    );
                }
            }

            return array;
        }

        return array;
    }

    private void normalizeTaskPattern(ObjectNode root) {
        JsonNode node = root.get("taskPattern");

        if (node == null || node.isNull()) {
            root.set(
"taskPattern",
                    emptyTaskPatternNode()
            );
            return;
        }

        if (node.isTextual()) {
            ObjectNode taskPattern =
                    emptyTaskPatternNode();

            taskPattern.put(
"name",
                    StrUtil.trim(node.asText(""))
            );

            root.set(
"taskPattern",
                    taskPattern
            );
            return;
        }

        if (!node.isObject()) {
            root.set(
"taskPattern",
                    emptyTaskPatternNode()
            );
            return;
        }

        ObjectNode taskPattern =
                (ObjectNode) node;

        normalizeTextField(taskPattern, "name");
        normalizeTextField(taskPattern, "intent");
        normalizeTextField(taskPattern, "targetType");
        normalizeTextField(taskPattern, "resultType");

        JsonNode semanticTags =
                taskPattern.get("semanticTags");

        if (semanticTags == null
                || !semanticTags.isArray()) {
            taskPattern.set(
"semanticTags",
                    objectMapper.createArrayNode()
            );
        }

        JsonNode attributes =
                taskPattern.get("attributes");

        if (attributes == null
                || !attributes.isObject()) {
            taskPattern.set(
"attributes",
                    objectMapper.createArrayNode()
            );
        }
    }

    private ObjectNode emptyTaskPatternNode() {
        ObjectNode node =
                objectMapper.createObjectNode();

        node.put("name", "");
        node.put("intent", "");
        node.put("targetType", "");
        node.put("resultType", "");

        node.set(
"semanticTags",
                objectMapper.createArrayNode()
        );

        node.set(
"attributes",
                objectMapper.createArrayNode()
        );

        return node;
    }

    private void normalizeTextField(
            ObjectNode node,
            String fieldName
    ) {
        JsonNode fieldNode =
                node.get(fieldName);

        if (fieldNode == null || fieldNode.isNull()) {
            node.put(fieldName, "");
            return;
        }

        node.put(
                fieldName,
                StrUtil.trim(fieldNode.asText(""))
        );
    }

    private void normalizeCapabilityChain(ObjectNode root) {
        JsonNode capabilityChain = root.get("capabilityChain");

        if (capabilityChain != null && capabilityChain.isArray()) {
            return;
        }

        JsonNode capabilityPhases = root.get("capabilityPhases");

        if (capabilityPhases != null && capabilityPhases.isArray()) {
            root.set("capabilityChain", capabilityPhases);
            root.remove("capabilityPhases");
            return;
        }

        JsonNode capabilities = root.get("capabilities");

        if (capabilities != null && capabilities.isArray()) {
            root.set("capabilityChain", capabilities);
            root.remove("capabilities");
            return;
        }

        root.set(
"capabilityChain",
                objectMapper.createArrayNode()
        );
    }

    private void normalizeToolParameterGuidelines(ObjectNode root) {
        JsonNode node = root.get("toolParameterGuidelines");

        if (node == null || node.isNull()) {
            root.set(
"toolParameterGuidelines",
                    objectMapper.createArrayNode()
            );
            return;
        }

        if (node.isArray()) {
            return;
        }

        if (node.isObject()) {
            ArrayNode arrayNode =
                    objectMapper.createArrayNode();

            node.fields().forEachRemaining(entry -> {
                ObjectNode item =
                        objectMapper.createObjectNode();

                item.put(
"toolName",
                        entry.getKey()
                );

                item.put(
"guideline",
                        entry.getValue() == null
                                ? ""
                                : entry.getValue().asText("")
                );

                arrayNode.add(item);
            });

            root.set(
"toolParameterGuidelines",
                    arrayNode
            );
            return;
        }

        root.set(
"toolParameterGuidelines",
                objectMapper.createArrayNode()
        );
    }

    private void normalizeAntiPatterns(ObjectNode root) {
        JsonNode antiPatterns = root.get("antiPatterns");

        if (antiPatterns != null && antiPatterns.isArray()) {
            return;
        }

        JsonNode pitfallsToAvoid =
                root.get("pitfallsToAvoid");

        if (pitfallsToAvoid != null
                && pitfallsToAvoid.isArray()) {
            root.set("antiPatterns", pitfallsToAvoid);
            root.remove("pitfallsToAvoid");
            return;
        }

        JsonNode avoidRules = root.get("avoidRules");

        if (avoidRules != null && avoidRules.isArray()) {
            root.set("antiPatterns", avoidRules);
            root.remove("avoidRules");
            return;
        }

        root.set(
"antiPatterns",
                objectMapper.createArrayNode()
        );
    }

    private void normalizeApplicabilityConditions(
            ObjectNode root
    ) {
        JsonNode node =
                root.get("applicabilityConditions");

        if (node == null || node.isNull()) {
            root.put("applicabilityConditions", "");
            return;
        }

        if (node.isTextual()) {
            return;
        }

        if (node.isArray()) {
            List<String> conditions =
                    new ArrayList<>();

            node.forEach(item -> {
                String text = item.asText("");
                if (StrUtil.isNotBlank(text)) {
                    conditions.add(StrUtil.trim(text));
                }
            });

            root.put(
"applicabilityConditions",
                    String.join("；", conditions)
            );
            return;
        }

        root.put(
"applicabilityConditions",
                node.asText("")
        );
    }

    private ExperienceExtractResultDTO convertToExperienceResult(
            LlmExperienceExtractResponseDTO response
    ) {
        if (response == null) {
            return null;
        }

        ExperienceFactsDTO facts =
                new ExperienceFactsDTO();

        facts.setCapabilities(
                cleanStringList(
                        response.getCapabilityChain()
                )
        );

        facts.setToolSequence(
                cleanStringList(
                        response.getToolSequence()
                )
        );

        facts.setToolParameterGuidelines(
                cleanToolParameterGuidelines(
                        response.getToolParameterGuidelines()
                )
        );

        facts.setConstraints(
                cleanStringList(
                        response.getConstraints()
                )
        );

        facts.setAvoidRules(
                cleanStringList(
                        response.getAntiPatterns()
                )
        );

        facts.setApplicableConditions(
                toConditionList(
                        response.getApplicabilityConditions()
                )
        );

        ExperienceTaskPatternDTO taskPattern =
                cleanTaskPattern(
                        response.getTaskPattern()
                );

        ExperienceExtractResultDTO result =
                new ExperienceExtractResultDTO();

        result.setValuable(
                Boolean.TRUE.equals(
                        response.getValuable()
                )
        );

        result.setTaskPattern(taskPattern);
        result.setFacts(facts);

        result.setExperienceSummary(
                buildExperienceSummary(
                        taskPattern,
                        facts,
                        result.getValuable()
                )
        );

        return result;
    }

    private ExperienceTaskPatternDTO cleanTaskPattern(
            ExperienceTaskPatternDTO taskPattern
    ) {
        if (taskPattern == null) {
            return emptyTaskPattern();
        }

        ExperienceTaskPatternDTO result =
                new ExperienceTaskPatternDTO();

        result.setName(
                StrUtil.trim(
                        taskPattern.getName()
                )
        );

        result.setIntent(
                StrUtil.trim(
                        taskPattern.getIntent()
                )
        );

        result.setTargetType(
                StrUtil.trim(
                        taskPattern.getTargetType()
                )
        );

        result.setResultType(
                StrUtil.trim(
                        taskPattern.getResultType()
                )
        );

        result.setSemanticTags(
                cleanStringList(
                        taskPattern.getSemanticTags()
                )
        );

        result.setAttributes(
                cleanTaskAttributes(
                        taskPattern.getAttributes()
                )
        );

        return result;
    }

    private List<ExperienceTaskAttributeDTO> cleanTaskAttributes(
            List<ExperienceTaskAttributeDTO> attributes
    ) {
        if (CollUtil.isEmpty(attributes)) {
            return List.of();
        }

        Map<String, ExperienceTaskAttributeDTO> resultMap =
                new LinkedHashMap<>();

        for (ExperienceTaskAttributeDTO item : attributes) {
            if (item == null) {
                continue;
            }

            String name =
                    StrUtil.trim(item.getName());

            String value =
                    StrUtil.trim(item.getValue());

            if (StrUtil.isBlank(name)
                    || StrUtil.isBlank(value)) {
                continue;
            }

            String uniqueKey =
                    name.toLowerCase();

            if (resultMap.containsKey(uniqueKey)) {
                continue;
            }

            ExperienceTaskAttributeDTO cleaned =
                    new ExperienceTaskAttributeDTO();

            cleaned.setName(name);
            cleaned.setValue(value);

            resultMap.put(
                    uniqueKey,
                    cleaned
            );
        }

        return new ArrayList<>(
                resultMap.values()
        );
    }

    private ExperienceTaskPatternDTO emptyTaskPattern() {
        return ExperienceTaskPatternDTO.builder()
                .name("")
                .intent("")
                .targetType("")
                .resultType("")
                .semanticTags(List.of())
                .attributes(List.of())
                .build();
    }

    private List<String> cleanStringList(
            List<String> values
    ) {
        if (CollUtil.isEmpty(values)) {
            return List.of();
        }

        return values.stream()
                .filter(Objects::nonNull)
                .map(StrUtil::trim)
                .filter(StrUtil::isNotBlank)
                .distinct()
                .toList();
    }

    private List<ToolParameterGuidelineDTO>
    cleanToolParameterGuidelines(
            List<ToolParameterGuidelineDTO> guidelines
    ) {
        if (CollUtil.isEmpty(guidelines)) {
            return List.of();
        }

        Map<String, ToolParameterGuidelineDTO> resultMap =
                new LinkedHashMap<>();

        for (ToolParameterGuidelineDTO item : guidelines) {
            if (item == null) {
                continue;
            }

            String toolName =
                    StrUtil.trim(item.getToolName());

            String guideline =
                    StrUtil.trim(item.getGuideline());

            if (StrUtil.isBlank(toolName)
                    || StrUtil.isBlank(guideline)) {
                continue;
            }

            String uniqueKey =
                    toolName + "|" + guideline;

            if (resultMap.containsKey(uniqueKey)) {
                continue;
            }

            ToolParameterGuidelineDTO cleaned =
                    new ToolParameterGuidelineDTO();

            cleaned.setToolName(toolName);
            cleaned.setGuideline(guideline);

            resultMap.put(uniqueKey, cleaned);
        }

        return new ArrayList<>(
                resultMap.values()
        );
    }

    private List<String> toConditionList(
            String applicabilityConditions
    ) {
        if (StrUtil.isBlank(applicabilityConditions)) {
            return List.of();
        }

        return List.of(
                StrUtil.trim(
                        applicabilityConditions
                )
        );
    }

    private String buildExperienceSummary(
            ExperienceTaskPatternDTO taskPattern,
            ExperienceFactsDTO facts,
            Boolean valuable
    ) {
        if (!Boolean.TRUE.equals(valuable)) {
            return "";
        }

        String taskName =
                taskPattern == null
                        ? "当前任务"
                        : StrUtil.blankToDefault(
                        taskPattern.getName(),
"当前任务"
                );

        int capabilityCount =
                facts == null
                        || facts.getCapabilities() == null
                        ? 0
                        : facts.getCapabilities().size();

        int toolCount =
                facts == null
                        || facts.getToolSequence() == null
                        ? 0
                        : facts.getToolSequence().size();

        return "%s需要经过%s个能力环节，并按规划调用%s个工具。"
                .formatted(
                        taskName,
                        capabilityCount,
                        toolCount
                );
    }

    private String buildPrompt(AiAgentRunEntity run) {
        return """
            你是智能体执行经验抽取器。

            你的任务是根据一次智能体运行记录，判断其中是否存在可供当前智能体后续复用的任务规划和工具调用经验。

            只抽取与以下内容有关的经验：
            1. 当前任务所属的抽象任务模式
            2. 完成任务涉及的能力链
            3. 工具调用顺序
            4. 每个工具的参数构造和调用指导
            5. 工具调用或能力执行约束
            6. 需要避免的错误调用方式
            7. 经验成立的适用条件

            taskPattern必须输出为JSON对象，并包含以下字段：

            1. name
            当前任务的规范化、抽象化名称。
            不得包含具体业务对象名称、对象编码、具体数值、具体日期或用户临时参数。

            2. intent
            当前任务的核心意图，只输出一个简洁的通用动作。
            例如：查询、预测、分析、诊断、控制、生成、校验、展示。

            3. targetType
            当前任务主要作用的对象类型。
            例如：水库、河道、地块、阀门、模型、数据表、地图。
            不得输出具体对象名称或编码。

            4. resultType
            当前任务期望获得的结果类型。
            例如：数据记录、对象列表、关联关系、预测结果、诊断结果、控制结果、图表、报告。

            5. semanticTags
            补充任务核心语义的字符串数组。
            只描述任务本身，不得包含工具名称、工具参数、内部引用键或执行步骤。

            6. attributes
            当前任务类型特有的扩展属性对象。
            只有任务确实存在对应特征时才输出属性，不得为了填充而编造。

            示例：

            {
              "name": "预测指定水库未来水位变化",
              "intent": "预测",
              "targetType": "水库",
              "resultType": "水位预测结果",
              "semanticTags": [
                "水位",
                "未来预测"
              ],
                "attributes": [
                  {
                    "name": "metric",
                    "value": "水位"
                  },
                  {
                    "name": "temporalScope",
                    "value": "未来短期"
                  }
                ]
            }

            重要限制：
            1. 当前结果默认只作为当前智能体的候选经验。
            2. 不要判断平台经验、领域经验或智能体经验层级。
            3. 不要推断业务领域。
            4. 不要把具体业务结果、具体数值、具体对象名称或具体时间当作通用经验。
            5. taskPattern.name必须抽象，例如写“预测指定水库的未来水位变化”，不要写具体水库名称。
            6. toolSequence中只能使用工具轨迹里真实出现的工具名称。
            7. capabilityChain表示能力环节，不是工具名称列表。
            8. toolParameterGuidelines必须输出数组，每个元素包含toolName和guideline。
            9. antiPatterns必须输出字符串数组。
            10. 如果只是普通问答或没有可复用的规划、组合、约束、纠错经验，则valuable=false。
            11. valuable=false时：
                taskPattern中的字符串输出空字符串；
                semanticTags输出空数组；
                attributes输出空对象；
                其他字符串输出空字符串；
                其他数组输出空数组。
            12. 必须只输出合法JSON，不要输出Markdown或解释。

            toolParameterGuidelines正确格式：
            [
              {
                "toolName": "data_runtime",
                "guideline": "先查看数据结构，再执行查询"
              }
            ]

            【用户问题】
            %s

            【智能体最终回答】
            %s

            【工具执行轨迹】
            %s

            【运行评价】
            综合评分：%s

            【运行统计】
            工具调用次数：%s
            工具成功次数：%s
            工具失败次数：%s
            运行耗时(ms)：%s
            """.formatted(
                StrUtil.nullToEmpty(
                        run.getUserQuestion()
                ),
                StrUtil.nullToEmpty(
                        run.getFinalAnswer()
                ),
                buildToolCallTrace(
                        run.getTraceJson()
                ),
                run.getOverallScore(),
                defaultNumber(
                        run.getToolCallCount()
                ),
                defaultNumber(
                        run.getToolSuccessCount()
                ),
                defaultNumber(
                        run.getToolFailedCount()
                ),
                defaultNumber(
                        run.getDurationMs()
                )
        );
    }

    private JsonObjectSchema taskPatternSchema() {
        JsonArraySchema semanticTagsSchema =
                JsonArraySchema.builder()
                        .items(
                                JsonStringSchema.builder()
                                        .build()
                        )
                        .build();

        JsonObjectSchema attributeItemSchema =
                JsonObjectSchema.builder()
                        .addStringProperty(
"name",
"扩展属性名称，例如metric、temporalScope、relatedObjectType、operation"
                        )
                        .addStringProperty(
"value",
"扩展属性值"
                        )
                        .required(
"name",
"value"
                        )
                        .build();

        JsonArraySchema attributesSchema =
                JsonArraySchema.builder()
                        .items(attributeItemSchema)
                        .build();

        return JsonObjectSchema.builder()
                .addStringProperty(
"name",
"规范化任务名称"
                )
                .addStringProperty(
"intent",
"任务核心意图"
                )
                .addStringProperty(
"targetType",
"任务主要作用对象类型"
                )
                .addStringProperty(
"resultType",
"任务结果类型"
                )
                .addProperty(
"semanticTags",
                        semanticTagsSchema
                )
                .addProperty(
"attributes",
                        attributesSchema
                )
                .required(
"name",
"intent",
"targetType",
"resultType",
"semanticTags",
"attributes"
                )
                .build();
    }

    private JsonSchema buildJsonSchema() {
        JsonObjectSchema toolParameterGuidelineSchema =
                JsonObjectSchema.builder()
                        .addStringProperty(
"toolName",
"工具真实名称，必须来自工具执行轨迹"
                        )
                        .addStringProperty(
"guideline",
"该工具的参数构造或调用指导"
                        )
                        .required(
"toolName",
"guideline"
                        )
                        .build();

        JsonArraySchema toolParameterGuidelinesSchema =
                JsonArraySchema.builder()
                        .items(
                                toolParameterGuidelineSchema
                        )
                        .build();

        return JsonSchema.builder()
                .name("agent_experience_extract")
                .rootElement(
                        JsonObjectSchema.builder()
                                .addProperty(
"valuable",
                                        JsonBooleanSchema.builder()
                                                .build()
                                )
                                .addProperty(
"taskPattern",
                                        taskPatternSchema()
                                )
                                .addProperty(
"capabilityChain",
                                        stringArraySchema()
                                )
                                .addProperty(
"toolSequence",
                                        stringArraySchema()
                                )
                                .addProperty(
"toolParameterGuidelines",
                                        toolParameterGuidelinesSchema
                                )
                                .addProperty(
"constraints",
                                        stringArraySchema()
                                )
                                .addProperty(
"antiPatterns",
                                        stringArraySchema()
                                )
                                .addStringProperty(
"applicabilityConditions",
"经验成立的适用条件"
                                )
                                .required(
"valuable",
"taskPattern",
"capabilityChain",
"toolSequence",
"toolParameterGuidelines",
"constraints",
"antiPatterns",
"applicabilityConditions"
                                )
                                .build()
                )
                .build();
    }

    private JsonArraySchema stringArraySchema() {
        return JsonArraySchema.builder()
                .items(
                        JsonStringSchema.builder()
                                .build()
                )
                .build();
    }

    private String callJsonLLM(
            String modelName,
            String prompt,
            JsonSchema jsonSchema
    ) {
        Triple<ChatModel, ?, String> triple =
                modelProvider.getAiJSONAssistant(
                        modelName
                );

        ChatRequest.Builder builder =
                ChatRequest.builder();

        if (Objects.equals(
                triple.getRight(),
                ModelProviderFormatEnums.OPENAI.getFormat()
        )) {
            builder.messages(
                            List.of(
                                    UserMessage.from(prompt)
                            )
                    )
                    .responseFormat(
                            ResponseFormat.builder()
                                    .type(
                                            ResponseFormatType.JSON
                                    )
                                    .jsonSchema(jsonSchema)
                                    .build()
                    );
        } else {
            builder.messages(
                    List.of(
                            SystemMessage.from(
"你必须只输出合法JSON，不要输出Markdown，不要输出解释。"
                            ),
                            UserMessage.from(prompt)
                    )
            );
        }

        String text = triple.getLeft()
                .chat(builder.build())
                .aiMessage()
                .text();

        return JSONRepairUtil.repair(text);
    }

    private String buildToolCallTrace(
            String traceJson
    ) {
        List<AgentRunTraceDTO> traces =
                parseTrace(traceJson);

        if (CollUtil.isEmpty(traces)) {
            return "无工具调用";
        }

        return traces.stream()
                .map(trace -> """
                        序号：%s
                        工具名称：%s
                        工具参数：%s
                        执行状态：%s
                        是否疑似重复：%s
                        耗时(ms)：%s
                        错误信息：%s
                        """.formatted(
                        trace.getIndex(),
                        StrUtil.blankToDefault(
                                trace.getToolName(),
""
                        ),
                        truncate(
                                StrUtil.nullToEmpty(
                                        trace.getArgs()
                                ),
                                1000
                        ),
                        StrUtil.blankToDefault(
                                trace.getStatus(),
""
                        ),
                        trace.getRedundant(),
                        trace.getDurationMs(),
                        StrUtil.blankToDefault(
                                trace.getErrorMessage(),
""
                        )
                ))
                .collect(
                        Collectors.joining("\n---\n")
                );
    }

    private List<AgentRunTraceDTO> parseTrace(
            String traceJson
    ) {
        if (StrUtil.isBlank(traceJson)) {
            return List.of();
        }

        try {
            return objectMapper.readValue(
                    traceJson,
                    new TypeReference<
                            List<AgentRunTraceDTO>
                            >() {
                    }
            );
        } catch (Exception e) {
            log.warn(
"Parse agent run trace failed",
                    e
            );
            return List.of();
        }
    }

    private String truncate(
            String text,
            int maxLength
    ) {
        if (StrUtil.isBlank(text)) {
            return "";
        }

        if (text.length() <= maxLength) {
            return text;
        }

        return text.substring(0, maxLength)
                + "...[truncated]";
    }

    private String defaultNumber(Object value) {
        return value == null
                ? "0"
                : String.valueOf(value);
    }
}
