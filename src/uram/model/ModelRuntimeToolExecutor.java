/*
 * Category-level model tool: inspects a bound model contract, resolves literal and reference-based inputs, and invokes the model pipeline.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import cn.codeluo.swcbs.aigc.constant.AiToolType;
import cn.codeluo.swcbs.aigc.constant.ModelRuntimeAction;
import cn.codeluo.swcbs.aigc.constant.RuntimeRefType;
import cn.codeluo.swcbs.aigc.dto.*;
import cn.codeluo.swcbs.aigc.entity.AiModelLibrary;
import cn.codeluo.swcbs.aigc.service.*;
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
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
@Slf4j
public class ModelRuntimeToolExecutor implements AiRuntimeToolExecutor<List<AiModelLibrary>> {

    private final AiModelLibraryService aiModelLibraryService;
    private final ModelRuntimePipelineService modelRuntimePipeline;
    private final RuntimeRefStoreService runtimeRefStoreService;
    private final ObjectMapper objectMapper;
    private final ModelDataAdapterService modelDataAdapterService;

    @Override
    public AiToolType type() {
        return AiToolType.MODEL;
    }

    @Override
    public List<RuntimeToolDefinition> buildTools(List<AiModelLibrary> configs,
                                                  SingleAgentRuntimeContext context) {
        if (CollUtil.isEmpty(configs)) {
            return List.of();
        }

        List<ModelLibraryDTO> models = configs.stream()
                .filter(m -> m.getId() != null)
                .map(m -> aiModelLibraryService.getModel(m.getId()))
                .filter(Objects::nonNull)
                .filter(m -> StrUtil.isNotBlank(m.getToolName()))
                .toList();

        if (CollUtil.isEmpty(models)) {
            return List.of();
        }

        return List.of(modelRuntime(models, context));

    }

    private RuntimeToolDefinition modelRuntime(List<ModelLibraryDTO> models,
                                               SingleAgentRuntimeContext context) {
        JsonObjectSchema schema = JsonObjectSchema.builder()
                .addStringProperty("action", """
                        模型运行时动作：
                        inspect_contract = 查询指定模型输入输出结构；
                        build_input = 根据字段来源构建模型输入包；
                        run = 执行指定模型。
                        """)
                .addStringProperty("tool_name", "模型工具名称，即 ModelLibraryDTO.toolName")
                .addStringProperty("input_key", "run动作使用。build_input返回的模型输入key")
                .addStringProperty("field_sources", """
                        build_input动作使用。字段来源JSON字符串。
                        格式：
                        {
                          "字段名": {"type":"literal","value":实际值},
                          "字段名": {"type":"ref","key":"RuntimeStore数据key"}
                        }
                        literal 表示用户问题中已经给出的直接值；
                        ref 表示来自数据库、业务链、模型或其他工具返回的 data_key/result_key。
                        """)
                .addStringProperty("input_path", "可选，从 input_key 指向的数据中提取模型真实输入的点路径，" +
"例如 input、data、result.input,主要用于业务链构造模型输入的时候提取输入数据使用")
                .required("action", "tool_name")
                .build();

        ToolSpecification specification = ToolSpecification.builder()
                .name("model_runtime")
                .description(buildModelRuntimeDescription(models))
                .parameters(schema)
                .build();

        ToolExecutor executor = (request, memoryId) -> {
            try {
                Map<String, Object> args = TransformUtils.parseArgs(request.arguments());

                String actionCode = Objects.toString(args.get("action"), null);
                String toolName = Objects.toString(args.get("tool_name"), null);

                if (StrUtil.isBlank(actionCode)) {
                    throw new IllegalArgumentException("action不能为空");
                }

                if (StrUtil.isBlank(toolName)) {
                    throw new IllegalArgumentException("tool_name不能为空");
                }

                ModelRuntimeAction action = ModelRuntimeAction.of(actionCode);
                ModelLibraryDTO model = findModelByToolName(models, toolName);

                return switch (action) {
                    case INSPECT_CONTRACT -> inspectContract(model);
                    case BUILD_INPUT -> buildInput(model, args, context);
                    case RUN -> runModel(model, args, context);
                };

            } catch (Exception e) {
                throw new RuntimeException("执行失败：" + e.getMessage());
            }
        };

        return new RuntimeToolDefinition(specification, executor);
    }

    /** Return declared model input metadata. The original output-schema line remains commented out. */
    private String inspectContract(ModelLibraryDTO model) throws JsonProcessingException {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tool", "model_runtime");
        result.put("action", "inspect_contract");
        result.put("tool_name", model.getToolName());
        result.put("model_name", model.getName());
        result.put("description", model.getDescription());
        result.put("input_schema", buildInputSchema(model));
//        result.put("output_schema", buildOutputSchemaForLlm(model));
        return objectMapper.writeValueAsString(result);
    }

    /** Resolve field sources, validate required inputs, and store the prepared input under a reference. */
    private String buildInput(ModelLibraryDTO model,
                              Map<String, Object> args,
                              SingleAgentRuntimeContext context) throws JsonProcessingException {
        Object fieldSourcesObj = args.get("field_sources");

        Map<String, FieldSourceDTO> fieldSources = parseFieldSources(fieldSourcesObj);
        Map<String, Object> inputData = resolveModelInputData(model, fieldSources);

        validateModelInput(model, inputData);

        Map<String, Object> schemaMap = new LinkedHashMap<>();
        schemaMap.put("type", "model_input");
        schemaMap.put("model_id", model.getId());
        schemaMap.put("model_name", model.getName());
        schemaMap.put("tool_name", model.getToolName());
        schemaMap.put("input_schema", buildInputSchema(model));

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("message", "模型输入构建成功");
        summary.put("tool_name", model.getToolName());
        summary.put("fields", inputData.keySet());

        RuntimeRefDTO ref = runtimeRefStoreService.saveJson(
                RuntimeRefType.MODEL_INPUT,
                inputData,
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
        result.put("tool", "model_runtime");
        result.put("action", "build_input");
        result.put("status", "success");
        result.put("model_name", model.getName());
        result.put("tool_name", model.getToolName());
        result.put("input_key", ref.getRefKey());
        result.put("input_status", "ready_for_run");
        result.put("included_fields", inputData.keySet());
        result.put("missing_fields", List.of());
        result.put("message", "模型输入已构建完成，input_key 已包含模型执行所需字段，可用于 action=run。");
        result.put("expire_at", ref.getExpireAt());

        return objectMapper.writeValueAsString(result);
    }

    /** Delegate professional computation to the configured model runtime pipeline. */
    private String runModel(ModelLibraryDTO model,
                            Map<String, Object> args,
                            SingleAgentRuntimeContext context) throws JsonProcessingException {
        String inputKey = Objects.toString(args.get("input_key"), null);
        String inputPath = Objects.toString(args.get("input_path"), "");

        if (StrUtil.isBlank(inputKey)) {
            throw new IllegalArgumentException("input_key不能为空，请先调用 model_runtime action=build_input 生成模型输入key");
        }

        ModelRuntimeResultDTO runtimeResult = modelRuntimePipeline.execute(
                model,
                inputKey,
                inputPath,
                context
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "success");
        result.put("tool", "model_runtime");
        result.put("action", "run");
        result.put("summary", runtimeResult.getSummary());
        result.put("schema", runtimeResult.getSchema());
        result.put("result_key", runtimeResult.getResultKey());
        result.put("expire_at", runtimeResult.getExpireAt());

        return objectMapper.writeValueAsString(result);
    }

    private ModelLibraryDTO findModelByToolName(List<ModelLibraryDTO> models, String toolName) {
        return models.stream()
                .filter(m -> Objects.equals(m.getToolName(), toolName))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("当前智能体未绑定模型工具：" + toolName));
    }

    private List<ModelFieldSchemaDTO> buildInputSchema(ModelLibraryDTO model) {
        if (model == null || CollUtil.isEmpty(model.getInputs())) {
            return List.of();
        }

        return model.getInputs();
    }

    private String buildModelRuntimeDescription(List<ModelLibraryDTO> models) {
        String modelList = models.stream()
                .map(this::buildModelSummary)
                .collect(Collectors.joining("\n"));

        return """
            模型运行时工具，用于查看模型契约、构建模型输入、执行专业模型。
            
            当前可用模型：
            %s
            
            使用原则：
            1. 如果任务涉及预测、评估、仿真、风险研判、趋势分析或调度优化，应优先判断是否需要调用模型。
            2. 模型清单中的“输入摘要”只用于规划，不代表完整输入结构。
            3. 准备调用模型前，应先使用 inspect_contract 查看完整 input_schema/output_schema。
            5. 如果模型输入还需要实时/历史数据，应先调用 data_runtime 查询，并可根据模型输入字段设置 result_schema_hint。
            6. 如果用户问题中已经给出某个字段值，应使用 literal，不要再向用户索要。
            7. 如果字段来自数据库、业务流、工具结果或模型结果，应使用 ref。
            8. 只有字段既不是用户给出的，也没有工具结果支撑时，才需要询问用户或先调用其他工具补齐。
            
            action 说明：
            
            【inspect_contract】
            作用：查看某个模型真实需要哪些输入字段，以及字段名、类型、示例和输出结构。
            何时调用：当你不清楚模型需要哪些字段，或需要确认字段名、类型、示例时调用。
            参数：
            - action = inspect_contract
            - tool_name
            
            【build_input】
            作用：根据模型 input_schema，为每个模型输入字段声明数据来源，并生成 input_key。
            何时调用：当你已经知道模型需要哪些字段，并且能为这些字段确定来源时调用。
            参数：
            - action = build_input
            - tool_name
            - field_sources
            
            build_input 的核心规则：
            1. field_sources 表示“每个模型输入字段的数据来源”，不是模型最终入参本身。
            2. build_input 不要求你直接拼出模型最终输入 JSON，而是要求你说明每个字段从 literal 还是 ref 获得。
            3. 系统会根据 field_sources 自动解析 literal、读取 ref、执行 path 提取和 mapping 映射，最终封装成 input_key。
            4. build_input 成功返回 input_key 后，说明模型真实输入已经封装完成。
            
            field_sources 的基本结构：
            {
              "模型字段名": {
                "type": "literal 或 ref",
                ...
              }
            }
            
            【literal】
            literal 表示字段值已经明确，值来自用户问题、上下文、固定参数或你已经明确知道的简单值。
            
            示例：
            {
              "station_name": {
                "type": "literal",
                "value": "<station_name>"
              },
              "forecast_hours": {
                "type": "literal",
                "value": 24
              }
            }
            
            【ref】
            ref 表示字段值需要从其他工具返回的 RuntimeStore key 中获取，例如 data_key、result_key、model_output_key。
            
            示例：
            {
              "water_level_series": {
                "type": "ref",
                "key": "table_xxx"
              }
            }
            
            【path】
            path 表示从 ref 指向的复杂对象中提取某一段子数据。
            
            例如上游结果是：
            {
              "summary": {...},
              "records": [
                {"tm": "2026-01-01", "value": 12.3}
              ]
            }
            
            如果模型字段只需要 records 数组，则可以写：
            {
              "target_series": {
                "type": "ref",
                "key": "model_output_xxx",
                "path": "records"
              }
            }
            
            【mapping】
            mapping 表示字段名映射，用于 ref 数据字段名和模型字段名不一致的情况。
            mapping 的 key 是模型需要的字段名，value 是 ref 数据中的字段名，大小写不要求完全一致。
            
            示例：
            数据库结果字段：
            collect_time, pressure_value
            
            模型需要字段：
            time, pressure
            
            field_sources 可以写为：
            {
              "sensor_series": {
                "type": "ref",
                "key": "table_xxx",
                "mapping": {
                  "time": "collect_time",
                  "pressure": "pressure_value"
                }
              }
            }
            
            综合示例：
            某水位预测模型需要：
            {
              "station_name": "测站名称",
              "forecast_hours": "预测时长",
              "water_level_series": "最近水位时序数据"
            }
            
            用户问题：
            “预测<station_name>未来24小时水位变化”
            
            如果已通过 data_runtime 获得最近水位数据：
            data_key = table_xxx
            
            则 field_sources 可以组织为：
            {
              "station_name": {
                "type": "literal",
                "value": "<station_name>"
              },
              "forecast_hours": {
                "type": "literal",
                "value": 24
              },
              "water_level_series": {
                "type": "ref",
                "key": "table_xxx"
              }
            }
            
            【run】
            作用：执行模型。
            何时调用：当你已经拥有 build_input 返回的 input_key 时调用。
            参数：
            - action = run
            - tool_name
            - input_key
            
            run 的关键规则：
            1. run 只接收 input_key，不接收模型真实字段。
            2. 不要因为 run 的参数里没有 station_name、forecast_hours 等字段，就认为缺少这些字段。
            3. 如果 build_input 已经成功返回 input_key，说明模型输入已经封装完成。
            """.formatted(modelList);
    }

    private String buildModelSummary(ModelLibraryDTO model) {
        String inputs = CollUtil.isEmpty(model.getInputs())
                ? "未配置"
                : model.getInputs().stream()
                .map(f -> f.getName() + ":" + StrUtil.blankToDefault(f.getType(), "未知"))
                .collect(Collectors.joining(", "));

        return """
            - %s
              tool_name: %s
              能力: %s
              输入摘要: %s
            """.formatted(
                StrUtil.blankToDefault(model.getName(), "未命名模型"),
                model.getToolName(),
                StrUtil.blankToDefault(model.getDescription(), "无说明"),
                inputs
        );
    }

    private Map<String, Object> resolveModelInputData(ModelLibraryDTO model,
                                                      Map<String, FieldSourceDTO> fieldSources) {
        Map<String, Object> inputData = new LinkedHashMap<>();

        for (Map.Entry<String, FieldSourceDTO> entry : fieldSources.entrySet()) {
            String fieldName = entry.getKey();
            FieldSourceDTO source = entry.getValue();

            if ("literal".equalsIgnoreCase(source.getType())) {
                inputData.put(fieldName, source.getValue());
                continue;
            }

            if ("ref".equalsIgnoreCase(source.getType())) {
                Object refData = runtimeRefStoreService.getData(source.getKey());
                RuntimeRefDTO refMeta = runtimeRefStoreService.getMeta(source.getKey());

                Object baseData;

                if (StrUtil.isNotBlank(source.getPath())) {
                    baseData = extractByPath(refData, source.getPath());
                } else {
                    AdaptResultDTO adapted = modelDataAdapterService.adapt(
                            refMeta,
                            refData,
                            findInputField(model, fieldName)
                    );
                    baseData = adapted.getData();
                }

                Object value = applyRefMapping(baseData, source.getMapping());

                inputData.put(fieldName, value);
                continue;
            }

            throw new IllegalArgumentException("不支持的字段来源类型：" + source.getType());
        }

        return inputData;
    }

    private ModelFieldSchemaDTO findInputField(ModelLibraryDTO model, String fieldName) {
        return buildInputSchema(model).stream()
                .filter(f -> Objects.equals(f.getName(), fieldName))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("模型输入字段不存在：" + fieldName));
    }

    private Object extractByPath(Object data, String path) {
        if (data == null || StrUtil.isBlank(path)) {
            return data;
        }

        Object current = data;

        for (String part : path.split("\\.")) {
            if (current instanceof Map<?, ?> map) {
                current = findValueSmart(map, part);
            } else {
                throw new IllegalArgumentException(
"无法从非对象结构中提取路径：" + path + "，失败节点：" + part
                );
            }

            if (current == null) {
                throw new IllegalArgumentException("ref数据中不存在路径：" + path);
            }
        }

        return current;
    }

    private Map<String, FieldSourceDTO> parseFieldSources(Object fieldSourcesObj) throws JsonProcessingException {
        if (fieldSourcesObj == null) {
            throw new IllegalArgumentException("field_sources不能为空");
        }

        if (fieldSourcesObj instanceof String str) {
            if (StrUtil.isBlank(str)) {
                throw new IllegalArgumentException("field_sources不能为空");
            }

            return objectMapper.readValue(
                    str,
                    new TypeReference<Map<String, FieldSourceDTO>>() {
                    }
            );
        }

        return objectMapper.convertValue(
                fieldSourcesObj,
                new TypeReference<Map<String, FieldSourceDTO>>() {
                }
        );
    }

    private Object applyRefMapping(Object refData, Map<String, String> mapping) {
        if (mapping == null || mapping.isEmpty()) {
            return refData;
        }

        if (refData instanceof List<?> list) {
            return list.stream()
                    .filter(item -> item instanceof Map)
                    .map(item -> mapOneRow((Map<?, ?>) item, mapping))
                    .toList();
        }

        if (refData instanceof Map<?, ?> map) {
            return mapOneRow(map, mapping);
        }

        return refData;
    }

    private Map<String, Object> mapOneRow(Map<?, ?> sourceRow,
                                          Map<String, String> mapping) {
        Map<String, Object> result = new LinkedHashMap<>();

        for (Map.Entry<String, String> entry : mapping.entrySet()) {
            String targetField = entry.getKey();
            String sourceField = entry.getValue();

            Object value = findValueSmart(sourceRow, sourceField);
            boolean found = containsKeySmart(sourceRow, sourceField);

            if (!found) {
                value = findValueSmart(sourceRow, targetField);
                found = containsKeySmart(sourceRow, targetField);
            }

            if (!found) {
                throw new IllegalArgumentException(
"ref数据字段映射失败。模型字段：" + targetField
                                + "，期望来源字段：" + sourceField
                                + "，当前可用字段：" + sourceRow.keySet()
                );
            }

            result.put(targetField, value);
        }

        return result;
    }

    private Object findValueSmart(Map<?, ?> row, String key) {
        if (row == null || key == null) {
            return null;
        }

        if (row.containsKey(key)) {
            return row.get(key);
        }

        String normalizedKey = normalizeFieldName(key);

        for (Map.Entry<?, ?> entry : row.entrySet()) {
            String currentKey = Objects.toString(entry.getKey(), "");

            if (key.equalsIgnoreCase(currentKey)) {
                return entry.getValue();
            }

            if (normalizedKey.equals(normalizeFieldName(currentKey))) {
                return entry.getValue();
            }
        }

        return null;
    }

    private boolean containsKeySmart(Map<?, ?> row, String key) {
        if (row == null || key == null) {
            return false;
        }

        if (row.containsKey(key)) {
            return true;
        }

        String normalizedKey = normalizeFieldName(key);

        for (Object k : row.keySet()) {
            String currentKey = Objects.toString(k, "");

            if (key.equalsIgnoreCase(currentKey)) {
                return true;
            }

            if (normalizedKey.equals(normalizeFieldName(currentKey))) {
                return true;
            }
        }

        return false;
    }

    private String normalizeFieldName(String name) {
        if (name == null) {
            return "";
        }

        return name
                .replace("_", "")
                .replace("-", "")
                .replace(" ", "")
                .toLowerCase();
    }

    private void validateModelInput(ModelLibraryDTO model, Map<String, Object> inputData) {
        List<ModelFieldSchemaDTO> inputSchema = buildInputSchema(model);

        for (ModelFieldSchemaDTO field : inputSchema) {
            if (Boolean.TRUE.equals(field.getRequired())) {
                Object value = inputData.get(field.getName());

                if (value == null) {
                    throw new IllegalArgumentException("缺少模型必填输入字段：" + field.getName());
                }

                if (value instanceof String str && StrUtil.isBlank(str)) {
                    throw new IllegalArgumentException("模型必填输入字段为空：" + field.getName());
                }
            }
        }
    }

}
