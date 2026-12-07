/*
 * Category-level workflow tool: inspects bound workflow contracts, executes a predefined workflow through the host engine, and stores the returned object by reference.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import cn.codeluo.swcbs.aigc.constant.AiToolType;
import cn.codeluo.swcbs.aigc.constant.RuntimeRefType;
import cn.codeluo.swcbs.aigc.dto.AiMessageResultDTO;
import cn.codeluo.swcbs.aigc.dto.BusinessFlowInputDTO;
import cn.codeluo.swcbs.aigc.dto.ChatMessageDTO;
import cn.codeluo.swcbs.aigc.dto.RuntimeRefDTO;
import cn.codeluo.swcbs.aigc.entity.AiBusinessLibrary;
import cn.codeluo.swcbs.aigc.entity.AiModelLibrary;
import cn.codeluo.swcbs.aigc.service.AiModelLibraryService;
import cn.codeluo.swcbs.aigc.service.RuntimeRefStoreService;
import cn.codeluo.swcbs.aigc.support.util.RuntimePreviewUtils;
import cn.codeluo.swcbs.aigc.support.util.TinyFlowExecutor;
import cn.codeluo.swcbs.aigc.support.util.TransformUtils;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.service.tool.ToolExecutor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class BusinessFlowRuntimeToolExecutor
        implements AiRuntimeToolExecutor<List<AiBusinessLibrary>> {

    private final ObjectMapper objectMapper;
    private final RuntimeRefStoreService runtimeRefStoreService;
    private final TinyFlowExecutor tinyFlowExecutor;

    @Override
    public AiToolType type() {
        return AiToolType.BUSINESS_FLOW;
    }

    @Override
    public List<RuntimeToolDefinition> buildTools(List<AiBusinessLibrary> flows,
                                                  SingleAgentRuntimeContext context) {
        if (CollUtil.isEmpty(flows)) {
            return List.of();
        }

        List<AiBusinessLibrary> enabledFlows = flows.stream()
                .filter(f -> "1".equals(f.getStatusType()))
                .toList();

        if (CollUtil.isEmpty(enabledFlows)) {
            return List.of();
        }

        return List.of(buildBusinessFlowRuntime(enabledFlows, context));

    }

    private RuntimeToolDefinition buildBusinessFlowRuntime(List<AiBusinessLibrary> flows,
                                                           SingleAgentRuntimeContext context) {
        JsonObjectSchema schema = JsonObjectSchema.builder()
                .addStringProperty("action", """
                        业务流动作：
                        inspect_contract = 查看业务流输入输出结构；
                        run = 执行业务流。
                        """)
                .addStringProperty("flow_id", "业务流ID。,如果执行action为run,则必填")
                .addStringProperty("flow_name", "业务流名称，如果执行action为run,则必填")
                .addStringProperty("inputs", """
                        run使用。业务流真实输入参数，JSON对象字符串。
                        例如：{"station_name":"<station_name>","target_date":"<date>"}
                        """)
                .required("action")
                .build();

        ToolSpecification specification = ToolSpecification.builder()
                .name("business_flow_runtime")
                .description(buildBusinessFlowRuntimeDescription(flows))
                .parameters(schema)
                .build();

        ToolExecutor executor = (request, memoryId) -> {
            try {

                Map<String, Object> args = TransformUtils.parseArgs(request.arguments());
                String action = Objects.toString(args.get("action"), null);

                if (StrUtil.isBlank(action)) {
                    throw new IllegalArgumentException("action不能为空");
                }

                return switch (action) {
                    case "inspect_contract" -> inspectContract(flows, args);
                    case "run" -> runBusinessFlow(flows, args, context);
                    default -> throw new IllegalArgumentException("不支持的业务流动作：" + action);
                };

            } catch (Exception e) {
                throw new RuntimeException("执行失败：" + e.getMessage());
            }
        };

        return new RuntimeToolDefinition(specification, executor);
    }

    private String buildBusinessFlowRuntimeDescription(List<AiBusinessLibrary> flows) {
        String flowList = flows.stream()
                .map(this::buildFlowSummary)
                .collect(Collectors.joining("\n"));

        return """
                    业务流运行时工具，用于查看业务流契约、构建业务流输入、执行平台业务流。
                
                    当前可用业务流：
                    %s
                
                    使用原则：
                    1. 如果用户任务业务流工具的描述，应优先考虑业务流。
                    2. 业务流通常只需要简单输入参数。
                    3. 准备执行业务流前，应先使用 inspect_contract 查看完整 input_schema/output_schema。
                    4. run 的 inputs 是业务流真实入参，如果用户已给出必要参数，可以直接 run
                    5. 不要编造业务流输入字段，字段应来自 input_schema 约束下的用户明确表达
                    6. 业务链也可能没有参数
                    run 示例：
                    {
                      "action": "run",
                      "flow_id": "<flow_id>",
                      "inputs": {
                        "station_name": "<station_name>",
                        "target_date": "<date>"
                      }
                    }
                """.formatted(flowList);
    }

    private String buildFlowSummary(AiBusinessLibrary flow) {
        return """
                - %s
                  flow_id: %s
                  描述: %s
                  输入摘要: %s
                """.formatted(
                StrUtil.blankToDefault(flow.getName(), "未命名业务流"),
                flow.getId(),
                StrUtil.blankToDefault(flow.getDescription(), "无"),
                parseSchemaNames(flow.getInputJson())
        );
    }

    private String inspectContract(List<AiBusinessLibrary> flows,
                                   Map<String, Object> args) throws JsonProcessingException {
        AiBusinessLibrary flow = resolveFlow(flows, args);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "success");
        result.put("tool", "business_flow_runtime");
        result.put("action", "inspect_contract");
        result.put("flow_id", flow.getId());
        result.put("flow_name", flow.getName());
        result.put("description", flow.getDescription());
        result.put("flow_visible", flow.getFlowVisible());
        result.put("input_schema", parseJsonArrayQuietly(flow.getInputJson()));
        result.put("output_schema", parseJsonArrayQuietly(flow.getOutputJson()));

        return objectMapper.writeValueAsString(result);
    }

    private String runBusinessFlow(List<AiBusinessLibrary> flows,
                                   Map<String, Object> args,
                                   SingleAgentRuntimeContext context) throws JsonProcessingException {
        AiBusinessLibrary flow = resolveFlow(flows, args);

        Map<String, Object> inputs = parseInputs(args.get("inputs"));
        validateBusinessFlowInput(flow, inputs);

        Map<String, Object> flowResult = executeBusinessFlow(flow.getFlowJson(), inputs, context);

        Map<String, Object> schemaMap = new LinkedHashMap<>();
        schemaMap.put("type", "business_flow_output");
        schemaMap.put("flow_id", flow.getId());
        schemaMap.put("flow_name", flow.getName());
        schemaMap.put("output_schema", parseJsonArrayQuietly(flow.getOutputJson()));

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("flow_id", flow.getId());
        summary.put("flow_name", flow.getName());

        RuntimeRefDTO ref = runtimeRefStoreService.saveJson(
                RuntimeRefType.BUSINESS_FLOW_OUTPUT,
                flowResult,
                schemaMap,
                summary,
                RuntimeRefSaveContext.builder()
                        .agentId(String.valueOf(context.getAgent().getSingleAgentId()))
                        .conversationId(context.getChatMessage().getConversationId())
                        .taskId(null)
                        .build(),
                Duration.ofHours(2)
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "success");
        result.put("tool", "business_flow_runtime");
        result.put("action", "run");
        result.put("flow_id", flow.getId());
        result.put("flow_name", flow.getName());
        result.put("result_key", ref.getRefKey());
        result.put("result_preview", RuntimePreviewUtils.buildPreview(flowResult));

        return objectMapper.writeValueAsString(result);
    }

    private Map<String, Object> executeBusinessFlow(String flowJson,
                                                    Map<String, Object> inputs,
                                                    SingleAgentRuntimeContext context) {

        if (StrUtil.isBlank(flowJson)) {
            throw new IllegalArgumentException("业务流flowJson不能为空");
        }

        if (inputs == null) {
            inputs = new LinkedHashMap<>();
        }

        List<AiModelLibrary> models = context.getAllModels();
        ChatMessageDTO chatMessage = context.getChatMessage();

        Consumer<AiMessageResultDTO> runtimeEventConsumer =
                context.getRuntimeEventConsumer();

        try {

            Map<String, Object> execute = tinyFlowExecutor.execute(
                    flowJson,
                    inputs,
                    null,
                    chatMessage,
                    null,
                    models,
                    runtimeEventConsumer
            );

            if (execute == null) {
                return new LinkedHashMap<>();
            }

            return execute;

        } catch (Exception e) {
            throw new RuntimeException("业务流执行失败：" + e.getMessage(), e);
        }
    }

    private AiBusinessLibrary resolveFlow(List<AiBusinessLibrary> flows,
                                          Map<String, Object> args) {
        String flowId = Objects.toString(args.get("flow_id"), null);
        String flowName = Objects.toString(args.get("flow_name"), null);

        if (StrUtil.isNotBlank(flowId)) {
            return flows.stream()
                    .filter(f -> Objects.equals(String.valueOf(f.getId()), flowId))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("未找到业务流 flow_id=" + flowId));
        }

        if (StrUtil.isNotBlank(flowName)) {
            List<AiBusinessLibrary> matched = flows.stream()
                    .filter(f -> StrUtil.containsIgnoreCase(f.getName(), flowName)
                            || StrUtil.containsIgnoreCase(flowName, f.getName()))
                    .toList();

            if (matched.size() == 1) {
                return matched.get(0);
            }

            if (matched.size() > 1) {
                throw new IllegalArgumentException("业务流名称不唯一，请使用flow_id。候选："
                        + matched.stream()
                        .map(f -> Map.of("flow_id", f.getId(), "name", f.getName()))
                        .toList());
            }
        }

        throw new IllegalArgumentException("请提供flow_id或flow_name");
    }

    private Map<String, Object> parseInputs(Object obj) throws JsonProcessingException {
        if (obj == null) {
            return new LinkedHashMap<>();
        }

        if (obj instanceof String str) {
            if (StrUtil.isBlank(str)) {
                return new LinkedHashMap<>();
            }
            return objectMapper.readValue(str, new TypeReference<Map<String, Object>>() {
            });
        }

        return objectMapper.convertValue(obj, new TypeReference<Map<String, Object>>() {
        });
    }

    private void validateBusinessFlowInput(AiBusinessLibrary flow,
                                           Map<String, Object> inputs) {
        List<Map<String, Object>> inputSchema = parseJsonArrayQuietly(flow.getInputJson());

        for (Map<String, Object> field : inputSchema) {
            String name = Objects.toString(field.get("name"), null);
            boolean required = Boolean.TRUE.equals(field.get("required"))
                    || "true".equalsIgnoreCase(Objects.toString(field.get("required"), ""));

            if (required && !inputs.containsKey(name)) {
                throw new IllegalArgumentException("业务流缺少必填输入字段：" + name);
            }
        }
    }

    private List<Map<String, Object>> parseJsonArrayQuietly(String json) {
        try {
            if (StrUtil.isBlank(json)) {
                return List.of();
            }
            return objectMapper.readValue(json, new TypeReference<List<Map<String, Object>>>() {
            });
        } catch (Exception e) {
            return List.of();
        }
    }

    private String parseSchemaNames(String json) {
        List<Map<String, Object>> fields = parseJsonArrayQuietly(json);

        if (CollUtil.isEmpty(fields)) {
            return "未配置";
        }

        return fields.stream()
                .map(f -> Objects.toString(f.get("name"), ""))
                .filter(StrUtil::isNotBlank)
                .collect(Collectors.joining(", "));
    }

}
