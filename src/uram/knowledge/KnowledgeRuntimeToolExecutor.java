/*
 * Category-level knowledge tool: selects a bound dataset and retrieves matching knowledge chunks using the host retrieval services.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import cn.codeluo.swcbs.aigc.constant.AiToolType;
import cn.codeluo.swcbs.aigc.constant.EmbedBizTypeEnums;
import cn.codeluo.swcbs.aigc.constant.KnowledgeModeEnums;
import cn.codeluo.swcbs.aigc.dto.AiMessageResultDTO;
import cn.codeluo.swcbs.aigc.dto.AiSliceReCallDTO;
import cn.codeluo.swcbs.aigc.dto.AiSliceReCallRequestDTO;
import cn.codeluo.swcbs.aigc.dto.ChatMessageDTO;
import cn.codeluo.swcbs.aigc.entity.AiDatasetEntity;
import cn.codeluo.swcbs.aigc.service.AiSliceService;
import cn.codeluo.swcbs.aigc.service.EmbeddingStoreService;
import cn.codeluo.swcbs.aigc.support.handler.rag.strategy.UnifiedRagStrategy;
import cn.codeluo.swcbs.aigc.support.handler.rag.strategy.impl.StandardQuestionAnswerStrategy;
import cn.codeluo.swcbs.aigc.support.handler.rag.strategy.impl.StandardRetrievalStrategy;
import cn.codeluo.swcbs.aigc.support.provider.EmbeddingProvider;
import cn.codeluo.swcbs.aigc.support.util.ChatMessageContextHolder;
import cn.codeluo.swcbs.aigc.support.util.TransformUtils;
import cn.codeluo.swcbs.common.core.constant.enums.YesNoEnum;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.spring.SpringUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.service.tool.ToolExecutor;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.filter.Filter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.util.*;
import java.util.stream.Collectors;

import static cn.codeluo.swcbs.aigc.support.provider.EmbeddingProvider.TEMP_ID;
import static dev.langchain4j.store.embedding.filter.MetadataFilterBuilder.metadataKey;
import static opennlp.tools.util.eval.FMeasure.recall;

@Component
@RequiredArgsConstructor
@Slf4j
public class KnowledgeRuntimeToolExecutor implements AiRuntimeToolExecutor<List<AiDatasetEntity>>{

    private final ObjectMapper objectMapper;
    private final EmbeddingStoreService embeddingStoreService;

    @Qualifier("standardQuestionAnswerStrategy")
    private final UnifiedRagStrategy standardQuestionAnswerStrategy;

    @Qualifier("vectorRetrievalAugmentedGenerationStrategy")
    private final UnifiedRagStrategy vectorRetrievalAugmentedGenerationStrategy;

    @Override
    public AiToolType type() {
        return AiToolType.KNOWLEDGE;
    }

    @Override
    public List<RuntimeToolDefinition> buildTools(List<AiDatasetEntity> datasets, SingleAgentRuntimeContext context) {
        if (CollUtil.isEmpty(datasets)) {
            return List.of();
        }

        return List.of(knowledgeRuntime(datasets, context));
    }

    private RuntimeToolDefinition knowledgeRuntime(List<AiDatasetEntity> datasets,
                                                   SingleAgentRuntimeContext context) {

        JsonObjectSchema schema = JsonObjectSchema.builder()
                .addStringProperty("query", "知识库检索问题或关键词，通常使用用户原始问题")
                .required("query")
                .build();

        ToolSpecification specification = ToolSpecification.builder()
                .name("knowledge_runtime")
                .description(buildDescription(datasets))
                .parameters(schema)
                .build();
        ToolExecutor executor = (request, memoryId) -> {
            try {
                Map<String, Object> args = TransformUtils.parseArgs(request.arguments());
                String query = Objects.toString(args.get("query"), "");

                if (StrUtil.isBlank(query)) {
                    throw new IllegalArgumentException("query不能为空");
                }

                AiDatasetEntity dataset = chooseDataset(query, datasets);

                if (dataset == null) {
                    throw new IllegalArgumentException("未找到可用知识库");
                }

                List<AiSliceReCallDTO> slices = recall(dataset, query);

                Map<String, Object> result = new LinkedHashMap<>();
                result.put("status", "success");
                result.put("tool", "knowledge_runtime");
                result.put("query", query);
                result.put("dataset", datasetInfo(dataset));
                result.put("empty", CollUtil.isEmpty(slices));
                result.put("chunks",slices);

                if (CollUtil.isEmpty(slices)) {
                    result.put("empty_message", StrUtil.blankToDefault(dataset.getEmptyDesc(), "知识库中未检索到相关内容"));
                }

                return objectMapper.writeValueAsString(result);

            } catch (Exception e) {
                return error(e);
            }
        };

        return new RuntimeToolDefinition(specification, executor);

    }

    private String buildDescription(List<AiDatasetEntity> datasets) {
        String datasetText = datasets.stream()
                .map(d -> """
                        - %s
                          id: %s
                          描述: %s
                          标签: %s
                          知识数量: %s
                        """.formatted(
                        StrUtil.blankToDefault(d.getName(), "未命名知识库"),
                        d.getId(),
                        StrUtil.blankToDefault(d.getDescription(), "无"),
                        d.getTags() == null ? "无" : String.join(",", d.getTags()),
                        d.getUnits()
                ))
                .collect(Collectors.joining("\n"));

        return """
                知识库检索工具。
                
                当前智能体绑定的知识库：
                %s
                
                使用规则：
                1. 当用户询问文档、制度、规范、说明、知识库内容、FAQ、操作指南等内容时使用。
                2. 本工具只负责检索相关知识片段，不负责最终总结回答。
                3. 如果检索结果为空，回答时应说明知识库中未找到充分依据。
                4. 不要编造知识库中没有的内容。
                5. query 应尽量使用用户原始问题，也可以保留关键限定词。
                """.formatted(datasetText);
    }

    private List<AiSliceReCallDTO> recall(AiDatasetEntity dataset,
                                          String query) {

        if (dataset == null || StrUtil.isBlank(query)) {
            return List.of();
        }

        AiSliceReCallRequestDTO request = new AiSliceReCallRequestDTO();
        request.setDatasetId(dataset.getId());
        request.setContent(query);
        request.setTopK(dataset.getTopK());
        request.setFullTextSearch(YesNoEnum.YES.getCode());
        request.setReRanking(YesNoEnum.NO.getCode());

        EmbeddingStore<TextSegment> embeddingStore =
                embeddingStoreService.embeddingStore(dataset.getCollectionName());

        if (YesNoEnum.YES.getCode().equals(dataset.getStandardFlag())
                || KnowledgeModeEnums.SERVICE.getMode().equals(dataset.getKnowledgeMode())) {

            List<AiSliceReCallDTO> standardSlices =
                    recallStandardQuestionAnswer(request, dataset, embeddingStore);

            if (CollUtil.isNotEmpty(standardSlices)) {
                return standardSlices;
            }
        }
        return recallVector(request, dataset, embeddingStore);
    }

    private List<AiSliceReCallDTO> recallVector(AiSliceReCallRequestDTO request,
                                                AiDatasetEntity dataset,
                                                EmbeddingStore<TextSegment> embeddingStore) {

        StandardRetrievalStrategy standardRetrievalStrategy =
                SpringUtil.getBean(StandardRetrievalStrategy.class);

        return standardRetrievalStrategy.performRetrieval(
                request,
                dataset,
                embeddingStore
        );
    }

    private List<AiSliceReCallDTO> recallStandardQuestionAnswer(AiSliceReCallRequestDTO request,
                                                                AiDatasetEntity dataset,
                                                                EmbeddingStore<TextSegment> embeddingStore) {
        StandardQuestionAnswerStrategy standardQuestionAnswerStrategy =
                SpringUtil.getBean(StandardQuestionAnswerStrategy.class);

        return standardQuestionAnswerStrategy.performRetrieval(
                request,
                dataset,
                embeddingStore
        );
    }

    private Map<String, Object> datasetInfo(AiDatasetEntity dataset) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", dataset.getId());
        map.put("name", dataset.getName());
        map.put("description", dataset.getDescription());
        return map;
    }

    private static AiDatasetEntity chooseDataset(String query,
                                                 List<AiDatasetEntity> aiDatasetEntities) {

        long totalStart = System.currentTimeMillis();

        log.info("[chooseDataset] 开始路由，query={}, datasetCount={}",
                query,
                aiDatasetEntities == null ? 0 : aiDatasetEntities.size());

        if (CollUtil.isEmpty(aiDatasetEntities)) {
            log.info("[chooseDataset] 知识库列表为空，直接返回，耗时={}ms",
                    System.currentTimeMillis() - totalStart);
            return null;
        }

        if (aiDatasetEntities.size() == 1) {
            AiDatasetEntity dataset = aiDatasetEntities.get(0);

            log.info("[chooseDataset] 单知识库，直接选择，datasetId={}, datasetName={}, 总耗时={}ms",
                    dataset.getId(),
                    dataset.getName(),
                    System.currentTimeMillis() - totalStart);

            return dataset;
        }

        long idsStart = System.currentTimeMillis();

        List<Long> ids = aiDatasetEntities.stream()
                .map(AiDatasetEntity::getId)
                .filter(Objects::nonNull)
                .toList();

        log.info("[chooseDataset] 提取datasetId完成，ids={}, 耗时={}ms",
                ids,
                System.currentTimeMillis() - idsStart);

        if (CollUtil.isEmpty(ids)) {
            log.info("[chooseDataset] datasetId为空，总耗时={}ms",
                    System.currentTimeMillis() - totalStart);
            return null;
        }

        try {

            long filterStart = System.currentTimeMillis();

            Filter idFilter = null;

            for (Long id : ids) {
                Filter f = metadataKey(TEMP_ID)
                        .isEqualTo(String.valueOf(id));

                idFilter = (idFilter == null) ? f : idFilter.or(f);
            }

            log.info("[chooseDataset] 构建ID过滤条件完成，datasetCount={}, 耗时={}ms",
                    ids.size(),
                    System.currentTimeMillis() - filterStart);

            long searchStart = System.currentTimeMillis();

            log.info("[chooseDataset] 开始EmbeddingProvider.search，query={}", query);

            EmbeddingSearchResult<TextSegment> searchResult =
                    EmbeddingProvider.search(
                            query,
                            metadataKey(EmbedBizTypeEnums.Fields.type)
                                    .isEqualTo(EmbedBizTypeEnums.DATASET.getType())
                                    .and(idFilter)
                    );

            long searchCost = System.currentTimeMillis() - searchStart;

            log.info("[chooseDataset] EmbeddingProvider.search结束，耗时={}ms，matchCount={}",
                    searchCost,
                    searchResult == null ? 0 : searchResult.matches().size());

            if (Objects.isNull(searchResult) || searchResult.matches().isEmpty()) {
                log.info("[chooseDataset] 未找到匹配知识库，总耗时={}ms",
                        System.currentTimeMillis() - totalStart);
                return null;
            }

            long parseStart = System.currentTimeMillis();

            String dataIdStr = searchResult.matches()
                    .get(0)
                    .embedded()
                    .metadata()
                    .getString(TEMP_ID);

            log.info("[chooseDataset] Top1解析完成，dataIdStr={}, score={}, 耗时={}ms",
                    dataIdStr,
                    searchResult.matches().get(0).score(),
                    System.currentTimeMillis() - parseStart);

            if (StrUtil.isBlank(dataIdStr)) {
                log.info("[chooseDataset] Top1未获取到datasetId，总耗时={}ms",
                        System.currentTimeMillis() - totalStart);
                return null;
            }

            Long dataId = Long.valueOf(dataIdStr);

            long matchStart = System.currentTimeMillis();

            AiDatasetEntity selectedDataset = aiDatasetEntities.stream()
                    .filter(dataset -> Objects.equals(dataset.getId(), dataId))
                    .findFirst()
                    .orElse(null);

            log.info("[chooseDataset] dataset匹配完成，datasetId={}, datasetName={}, 耗时={}ms",
                    selectedDataset == null ? null : selectedDataset.getId(),
                    selectedDataset == null ? null : selectedDataset.getName(),
                    System.currentTimeMillis() - matchStart);

            log.info("[chooseDataset] 路由结束，总耗时={}ms，其中EmbeddingProvider.search={}ms",
                    System.currentTimeMillis() - totalStart,
                    searchCost);

            return selectedDataset;

        } catch (Exception e) {

            log.error("[chooseDataset] 路由异常，总耗时={}ms",
                    System.currentTimeMillis() - totalStart,
                    e);

            return null;
        }
    }

//    private static AiDatasetEntity chooseDataset(String query,
//                                                 List<AiDatasetEntity> aiDatasetEntities) {
//        if (CollUtil.isEmpty(aiDatasetEntities)) {
//            return null;
//        }
//
//        if (aiDatasetEntities.size() == 1) {
//            return aiDatasetEntities.get(0);
//        }
//
//        List<Long> ids = aiDatasetEntities.stream()
//                .map(AiDatasetEntity::getId)
//                .filter(Objects::nonNull)
//                .toList();
//
//        if (CollUtil.isEmpty(ids)) {
//            return null;
//        }
//
//        try {
//            Filter idFilter = null;
//
//            for (Long id : ids) {
//                Filter f = metadataKey(TEMP_ID).isEqualTo(String.valueOf(id));
//                idFilter = (idFilter == null) ? f : idFilter.or(f);
//            }
//
//            EmbeddingSearchResult<TextSegment> searchResult = EmbeddingProvider.search(
//                    query,
//                    metadataKey(EmbedBizTypeEnums.Fields.type)
//                            .isEqualTo(EmbedBizTypeEnums.DATASET.getType())
//                            .and(idFilter)
//            );
//
//            if (Objects.isNull(searchResult) || searchResult.matches().isEmpty()) {
//                return null;
//            }
//
//            String dataIdStr = searchResult.matches()
//                    .get(0)
//                    .embedded()
//                    .metadata()
//                    .getString(TEMP_ID);
//
//            if (StrUtil.isBlank(dataIdStr)) {
//                return null;
//            }
//
//            Long dataId = Long.valueOf(dataIdStr);
//
//            return aiDatasetEntities.stream()
//                    .filter(dataset -> Objects.equals(dataset.getId(), dataId))
//                    .findFirst()
//                    .orElse(null);
//
//        } catch (Exception e) {
//            return null;
//        }
//    }

    private String error(Exception e) {
        try {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("status", "error");
            result.put("tool", "knowledge_runtime");
            result.put("message", e.getMessage());
            return objectMapper.writeValueAsString(result);
        } catch (Exception ex) {
            return "{\"status\":\"error\",\"tool\":\"knowledge_runtime\",\"message\":\"知识库工具执行失败\"}";
        }
    }

}
