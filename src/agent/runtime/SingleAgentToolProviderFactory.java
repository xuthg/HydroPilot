/*
 * Registers category-level tools for resources bound to the current domain agent. Visualization is an internal capability.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import cn.codeluo.swcbs.aigc.constant.AiToolType;
import cn.codeluo.swcbs.aigc.entity.*;
import cn.hutool.core.collection.CollUtil;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.service.tool.ToolProviderResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class SingleAgentToolProviderFactory {

    private final AiRuntimeToolExecutorFactory executorFactory;

    public ToolProvider build(SingleAgentRuntimeContext context) {
        return request -> {
            ToolProviderResult.Builder builder = ToolProviderResult.builder();

            addDatabaseTools(builder, context);
            addKnowledgeTools(builder, context);
            addBusinessFlowTools(builder, context);
            addVisualizationTools(builder, context);
            addModelTools(builder, context);
            addGraphTools(builder, context);

            return builder.build();
        };
    }

    private void addDatabaseTools(ToolProviderResult.Builder builder,
                                  SingleAgentRuntimeContext context) {
        if (context.getDataEntity() == null) {
            return;
        }

        AiRuntimeToolExecutor<AiDataEntity> executor =
                executorFactory.get(AiToolType.DATABASE);
        for (RuntimeToolDefinition tool : executor.buildTools(context.getDataEntity(), context)) {
            builder.add(tool.specification(), tool.executor());
        }
    }

    private void addModelTools(ToolProviderResult.Builder builder,
                               SingleAgentRuntimeContext context) {
        if (CollUtil.isEmpty(context.getModels())) {
            return;
        }

        AiRuntimeToolExecutor<List<AiModelLibrary>> executor =
                executorFactory.get(AiToolType.MODEL);

        for (RuntimeToolDefinition tool : executor.buildTools(context.getModels(), context)) {
            builder.add(tool.specification(), tool.executor());
        }
    }

    private void addKnowledgeTools(ToolProviderResult.Builder builder,
                                   SingleAgentRuntimeContext context) {
        List<AiDatasetEntity> knowledgeDatasets = context.getKnowledgeDataset();

        if (CollUtil.isEmpty(knowledgeDatasets)) {
            return;
        }

        AiRuntimeToolExecutor<List<AiDatasetEntity>> executor =
                executorFactory.get(AiToolType.KNOWLEDGE);

        for (RuntimeToolDefinition tool : executor.buildTools(knowledgeDatasets, context)) {
            builder.add(tool.specification(), tool.executor());
        }
    }

    private void addBusinessFlowTools(ToolProviderResult.Builder builder,
                                      SingleAgentRuntimeContext context) {
        if (CollUtil.isEmpty(context.getBusinessLibraries())) {
            return;
        }

        AiRuntimeToolExecutor<List<AiBusinessLibrary>> executor =
                executorFactory.get(AiToolType.BUSINESS_FLOW);

        for (RuntimeToolDefinition tool : executor.buildTools(context.getBusinessLibraries(), context)) {
            builder.add(tool.specification(), tool.executor());
        }
    }

    private void addVisualizationTools(ToolProviderResult.Builder builder,
                                       SingleAgentRuntimeContext context) {
        AiRuntimeToolExecutor<Object> executor =
                executorFactory.get(AiToolType.VISUALIZATION);

        for (RuntimeToolDefinition tool : executor.buildTools(null, context)) {
            builder.add(tool.specification(), tool.executor());
        }
    }

    private void addGraphTools(ToolProviderResult.Builder builder,
                               SingleAgentRuntimeContext context) {
        if (context.getWaterNetGraph() == null) {
            return;
        }

        AiRuntimeToolExecutor<AiKnowledgeGraphCanvasEntity> executor =
                executorFactory.get(AiToolType.GRAPH);

        for (RuntimeToolDefinition tool : executor.buildTools(context.getWaterNetGraph(), context)) {
            builder.add(tool.specification(), tool.executor());
        }
    }
}
