/*
 * Category-level visualization tool: obtains a referenced result, selects a visualization intent, constructs a plan, and delegates rendering to the host implementation.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import cn.codeluo.swcbs.aigc.constant.AiToolType;
import cn.codeluo.swcbs.aigc.constant.ModelProviderFormatEnums;
import cn.codeluo.swcbs.aigc.constant.RuntimeVisualizationType;
import cn.codeluo.swcbs.aigc.dto.AiMessageResultDTO;
import cn.codeluo.swcbs.aigc.dto.RuntimeRefDTO;
import cn.codeluo.swcbs.aigc.record.VisualizationEncoding;
import cn.codeluo.swcbs.aigc.record.VisualizationIntent;
import cn.codeluo.swcbs.aigc.record.VisualizationPlan;
import cn.codeluo.swcbs.aigc.service.AiAssistantService;
import cn.codeluo.swcbs.aigc.service.RuntimeRefStoreService;
import cn.codeluo.swcbs.aigc.support.executor.renderer.RuntimeVisualizationRenderer;
import cn.codeluo.swcbs.aigc.support.executor.renderer.VisualizationPlanBuildContext;
import cn.codeluo.swcbs.aigc.support.executor.renderer.VisualizationPlanBuilder;
import cn.codeluo.swcbs.aigc.support.provider.ModelProvider;
import cn.codeluo.swcbs.aigc.support.util.JSONRepairUtil;
import cn.codeluo.swcbs.aigc.support.util.RuntimePreviewUtils;
import cn.codeluo.swcbs.aigc.support.util.TransformUtils;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.chat.request.ResponseFormatType;
import dev.langchain4j.model.chat.request.json.JsonArraySchema;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonSchema;
import dev.langchain4j.service.tool.ToolExecutor;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.tuple.Triple;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class VisualizationRuntimeToolExecutor implements AiRuntimeToolExecutor<Object> {

    private final RuntimeRefStoreService runtimeRefStoreService;
    private final ObjectMapper objectMapper;
    private final ModelProvider modelProvider;
    private final List<RuntimeVisualizationRenderer> renderers;
    private final List<VisualizationPlanBuilder> planBuilders;

    @Override
    public AiToolType type() {
        return AiToolType.VISUALIZATION;
    }

    @Override
    /** Expose the category-level visualization capability. */
    public List<RuntimeToolDefinition> buildTools(Object config,
                                                  SingleAgentRuntimeContext context) {
        return List.of(visualizationRuntime(context));
    }

    private RuntimeToolDefinition visualizationRuntime(SingleAgentRuntimeContext context) {
        JsonObjectSchema schema = JsonObjectSchema.builder()
                .addStringProperty("ref_key", "需要展示的数据引用key，可以是data_key、result_key、business_flow_output等")
                .addStringProperty("view_type", "可选，用户指定展示类型：" + RuntimeVisualizationType.formatForPrompt())
                .addStringProperty("title", "可选，展示标题")
                .required("ref_key")
                .build();

        ToolSpecification specification = ToolSpecification.builder()
                .name("visualization_runtime")
                .description("""
                        运行时可视化展示工具。

                        用于把 RuntimeStore 中的数据转换为前端可直接渲染的展示结果，并通过流式消息推送给前端。
                        
                        支持的展示包括：
                                - 表格、折线图、柱状图、饼图、热力图等常规数据展示；
                                - 已有图片等媒体资源展示。

                        使用规则：
                        - ref_key 必须来自前面工具返回的数据引用。
                        - view_type 可选；用户明确指定图表类型时填写，否则不填，由工具判断。
                        - 本工具不会保存 visualization_key，展示结果会直接推送前端。
                        - 工具内部会先让 LLM 判断展示类型和字段角色，再用完整数据生成最终图表。
                        """)
                .parameters(schema)
                .build();

        ToolExecutor executor = (request, memoryId) -> {
            try {
                Map<String, Object> args = TransformUtils.parseArgs(request.arguments());

                String refKey = Objects.toString(args.get("ref_key"), null);
                String requestedViewType = Objects.toString(args.get("view_type"), null);
                String title = Objects.toString(args.getOrDefault("title", "数据展示"));

                if (StrUtil.isBlank(refKey)) {
                    throw new IllegalArgumentException("ref_key不能为空");
                }

                Object rawData = runtimeRefStoreService.getData(refKey);
                RuntimeRefDTO meta = runtimeRefStoreService.getMeta(refKey);

                Object preview = RuntimePreviewUtils.compactValue(rawData);

                VisualizationIntent intent = classifyVisualization(
                        context,
                        requestedViewType,
                        title,
                        meta,
                        preview
                );

                if (!intent.renderable()) {
                    return objectMapper.writeValueAsString(Map.of(
"status", "success",
"tool", "visualization_runtime",
"renderable", false,
"message", StrUtil.blankToDefault(intent.reason(), "当前数据不适合生成可视化展示")
                    ));
                }

                VisualizationPlanBuildContext planContext = new VisualizationPlanBuildContext(
                        context,
                        intent.viewType(),
                        requestedViewType,
                        title,
                        meta,
                        preview
                );

                VisualizationPlan plan = planBuilders.stream()
                        .filter(builder -> builder.supports(intent.viewType()))
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("不支持的展示规划类型：" + intent.viewType()))
                        .build(planContext);

                if (!plan.renderable()) {
                    return objectMapper.writeValueAsString(Map.of(
"status", "success",
"tool", "visualization_runtime",
"renderable", false,
"message", StrUtil.blankToDefault(plan.reason(), "当前数据不适合生成该类型展示")
                    ));
                }

                Map<String, Object> view = renderers.stream()
                        .filter(renderer -> renderer.supports(plan))
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("不支持的展示渲染类型：" + plan.viewType()))
                        .render(title, rawData, plan);

                emitVisualization(context, view);

                Map<String, Object> result = new LinkedHashMap<>();
                result.put("status", "success");
                result.put("tool", "visualization_runtime");
                result.put("renderable", true);
                result.put("view_type", plan.viewType());
                result.put("message", "已生成可视化展示并推送前端");

                if (StrUtil.isNotBlank(requestedViewType)
                        && !Objects.equals(requestedViewType, plan.viewType())) {
                    result.put("fallback", true);
                    result.put("requested_view_type", requestedViewType);
                    result.put("reason", plan.reason());
                }

                return objectMapper.writeValueAsString(result);

            } catch (Exception e) {
                throw new RuntimeException("渲染失败：" + e.getMessage());
            }
        };

        return new RuntimeToolDefinition(specification, executor);
    }

    private VisualizationIntent classifyVisualization(SingleAgentRuntimeContext context,
                                                      String requestedViewType,
                                                      String title,
                                                      RuntimeRefDTO meta,
                                                      Object dataPreview) throws JsonProcessingException {
        String prompt = """
            你是数据展示类型判断器。

            你的任务：
            只判断当前数据是否适合展示，以及最适合的展示类型。
            不要生成字段映射，不要生成 ECharts option，不要生成 columns，不要填充完整数据。

            可选 view_type：
            %s

            用户指定 view_type：
            %s

            标题：
            %s

            展示类型判断规则：
            - table：通用表格，适合结构化列表、明细数据、字段多的数据。
            - line_chart：折线图，适合时间序列、连续趋势变化。
            - bar_chart：柱状图，适合分类对比、数量对比、排名。
            - pie_chart：饼图，适合少量分类占比，且数值能组成一个整体。
            - heatmap：热力图，适合二维分类矩阵，例如 时间 x 测站 的值。
            - media：适合展示已有媒体资源链接。
                  当前支持 image 场景。
   
            如果用户指定 view_type：
            - 数据支持时优先满足用户指定类型；
            - 数据明显不支持时，选择更合适的类型，并在 reason 中说明。

            如果数据完全不适合展示，则 renderable=false。

            Runtime schema：
            %s

            数据预览：
            %s

            只输出 JSON：
            {
              "renderable": true,
              "view_type": "line_chart",
              "reason": ""
            }
            """.formatted(
                RuntimeVisualizationType.formatForPrompt(),
                StrUtil.blankToDefault(requestedViewType, "未指定"),
                title,
                safeJson(meta == null ? null : meta.getSchema()),
                safeJson(dataPreview)
        );

        String text = callJsonLLM(context, prompt, buildIntentJsonSchema());
        Map<String, Object> json = readJsonMap(text);

        boolean renderable = Boolean.TRUE.equals(json.get("renderable"))
                || "true".equalsIgnoreCase(Objects.toString(json.get("renderable"), ""));

        String viewType = Objects.toString(json.get("view_type"), RuntimeVisualizationType.TABLE.getCode());

        if (!RuntimeVisualizationType.contains(viewType)) {
            viewType = RuntimeVisualizationType.TABLE.getCode();
        }

        String reason = Objects.toString(json.get("reason"), "");

        return new VisualizationIntent(renderable, viewType, reason);
    }

    private JsonSchema buildIntentJsonSchema() {
        return JsonSchema.builder()
                .name("VisualizationIntentSchema")
                .rootElement(JsonObjectSchema.builder()
                        .addBooleanProperty("renderable", "是否可以展示")
                        .addStringProperty("view_type", "展示类型")
                        .addStringProperty("reason", "原因")
                        .required("renderable", "view_type")
                        .additionalProperties(false)
                        .build())
                .build();
    }

    private String callJsonLLM(SingleAgentRuntimeContext context,
                               String prompt,
                               JsonSchema jsonSchema) {
        Triple<ChatModel, AiAssistantService, String> triple =
                modelProvider.getAiJSONAssistant(context.getChatMessage().getModelName());

        ChatRequest.Builder builder = ChatRequest.builder();

        if (Objects.equals(triple.getRight(), ModelProviderFormatEnums.OPENAI.getFormat())) {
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

    private void emitVisualization(SingleAgentRuntimeContext context,
                                   Map<String, Object> view) {
        if (context.getRuntimeEventConsumer() == null) {
            return;
        }

        AiMessageResultDTO dto = new AiMessageResultDTO();
        dto.setVisualization(view);
        context.getRuntimeEventConsumer().accept(dto);
    }

    private Map<String, Object> toStringKeyMap(Map<?, ?> map) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            result.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return result;
    }

    private Map<String, Object> readJsonMap(String json) throws JsonProcessingException {
        if (StrUtil.isBlank(json)) {
            return new LinkedHashMap<>();
        }

        return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
    }

    private String safeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return String.valueOf(obj);
        }
    }

}
