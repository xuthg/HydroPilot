/*
 * Resolves the input reference, adapts it to an HTTP request, calls the registered model and stores the structured output.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.service.impl;

import cn.codeluo.swcbs.aigc.constant.RuntimeRefType;
import cn.codeluo.swcbs.aigc.dto.*;
import cn.codeluo.swcbs.aigc.service.ModelRuntimePipelineService;
import cn.codeluo.swcbs.aigc.service.RuntimeRefStoreService;
import cn.codeluo.swcbs.aigc.support.executor.RestModelInvoker;
import cn.codeluo.swcbs.aigc.support.executor.RuntimeModelInputAdapter;
import cn.codeluo.swcbs.aigc.support.executor.RuntimeRefSaveContext;
import cn.codeluo.swcbs.aigc.support.executor.SingleAgentRuntimeContext;
import cn.codeluo.swcbs.aigc.support.util.RuntimePreviewUtils;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class ModelRuntimePipelineServiceImpl implements ModelRuntimePipelineService {

    private final RuntimeRefStoreService runtimeRefStoreService;
    private final RuntimeModelInputAdapter runtimeModelInputAdapter;
    private final RestModelInvoker restModelInvoker;

    @Override
    public ModelRuntimeResultDTO execute(
            ModelLibraryDTO model,
            String inputKey,
            String inputPath,
            SingleAgentRuntimeContext context) {

        // Obtain the caller-provided session token; no token is embedded in this source.
        String token = context.getChatMessage()
                .getExtDetails()
                .getAccessToken();

        Object inputData = runtimeRefStoreService.getData(inputKey);

        if (StrUtil.isNotBlank(inputPath)) {
            inputData = extractByPath(inputData, inputPath);
        }

        Map<String, Object> inputMap = normalizeInputMap(inputData);

        ModelInvokeRequestDTO invokeRequest =
                runtimeModelInputAdapter.adapt(model, inputMap);

        Object response = restModelInvoker.invoke(
                model,
                invokeRequest,
                token
        );

        Map<String, Object> schema = buildOutputSchema(model);
        Map<String, Object> summary = buildOutputSummary(model, response);

        RuntimeRefDTO ref = runtimeRefStoreService.saveJson(
                RuntimeRefType.MODEL_OUTPUT,
                response,
                schema,
                summary,
                RuntimeRefSaveContext.builder()
                        .agentId(String.valueOf(context.getAgent().getSingleAgentId()))
                        .conversationId(context.getChatMessage().getConversationId())
                        .taskId(null)
                        .build(),
                Duration.ofHours(2)
        );

        return ModelRuntimeResultDTO.builder()
                .resultKey(ref.getRefKey())
                .summary(summary)
                .schema(schema)
                .expireAt(ref.getExpireAt())
                .build();
    }

    private Map<String, Object> normalizeInputMap(Object inputData) {
        if (inputData instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((k, v) -> result.put(Objects.toString(k), v));
            return result;
        }

        throw new IllegalArgumentException("模型输入数据必须是JSON对象");
    }

    private Object extractByPath(Object data, String path) {
        if (data == null || StrUtil.isBlank(path)) {
            return data;
        }

        Object current = data;

        for (String part : path.split("\\.")) {
            if (current == null) {
                return null;
            }

            if (current instanceof Map<?, ?> map) {
                current = map.get(part);
                continue;
            }

            return null;
        }

        return current;
    }

    private Map<String, Object> buildOutputSummary(ModelLibraryDTO model, Object response) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("message", "模型执行成功");
        summary.put("model_name", model.getName());
        summary.put("preview", RuntimePreviewUtils.compactValue(response));

        return summary;
    }

    private Map<String, Object> buildOutputSchema(ModelLibraryDTO model) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "model_output");
        schema.put("model_id", model.getId());
        schema.put("model_name", model.getName());
        schema.put("tool_name", model.getToolName());

        List<ModelFieldSchemaDTO> exports = CollUtil.isEmpty(model.getOutputs())
                ? List.of()
                : model.getOutputs().stream()
                .map(o -> {
                    ModelFieldSchemaDTO dto = new ModelFieldSchemaDTO();
                    dto.setName(o.getName());
                    dto.setDescription(o.getDescription());
                    dto.setType(o.getType());
                    dto.setReference(o.getReference());
                    dto.setItemSchema(o.getItemSchema());
                    return dto;
                })
                .toList();

        schema.put("exports", exports);

        return schema;
    }
}
