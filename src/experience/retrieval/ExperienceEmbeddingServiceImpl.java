/*
 * Stores, retrieves, replaces, and deactivates agent-specific semantic experience indexes, coordinated with relational experience records.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.service.impl;

import cn.codeluo.swcbs.aigc.constant.EmbedBizTypeEnums;
import cn.codeluo.swcbs.aigc.dto.ExperienceExtractResultDTO;
import cn.codeluo.swcbs.aigc.dto.ExperienceRecallDTO;
import cn.codeluo.swcbs.aigc.dto.ExperienceTaskPatternDTO;
import cn.codeluo.swcbs.aigc.entity.AiAgentExperienceEntity;
import cn.codeluo.swcbs.aigc.service.AiAgentExperienceService;
import cn.codeluo.swcbs.aigc.service.EmbeddingStoreService;
import cn.codeluo.swcbs.aigc.service.ExperienceEmbeddingService;
import cn.codeluo.swcbs.aigc.support.executor.experience.ExperienceRecallTextBuilder;
import cn.codeluo.swcbs.aigc.support.provider.ModelProvider;
import cn.codeluo.swcbs.common.core.constant.enums.YesNoEnum;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.annotation.JsonInclude;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.DimensionAwareEmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.filter.Filter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static dev.langchain4j.store.embedding.filter.MetadataFilterBuilder.metadataKey;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExperienceEmbeddingServiceImpl
        implements ExperienceEmbeddingService {

    private static final String EXPERIENCE_COLLECTION_PREFIX =
"agent_experience_";

    private static final String EXPERIENCE_ID =
"experienceId";

    private static final String AGENT_ID =
"agentId";

    private final ModelProvider modelProvider;

    private final EmbeddingStoreService embeddingStoreService;

    private final ExperienceRecallTextBuilder recallTextBuilder;

    private final AiAgentExperienceService aiAgentExperienceService;

    @Override
    public void save(
            AiAgentExperienceEntity entity,
            ExperienceExtractResultDTO extractResult
    ) {

        if (entity == null
                || entity.getId() == null
                || extractResult == null) {
            throw new IllegalArgumentException(
"Experience save parameters invalid"
            );
        }

        String content =
                recallTextBuilder.build(
                        extractResult
                );

        if (StrUtil.isBlank(content)) {
            throw new IllegalStateException(
"Experience recall text empty, experienceId="
                            + entity.getId()
            );
        }

        Embedding embedding =
                buildEmbedding(
                        content
                );

        if (embedding == null) {
            throw new IllegalStateException(
"Experience embedding unavailable, experienceId="
                            + entity.getId()
            );
        }

        Map<String, Object> metadataMap =
                new HashMap<>();

        metadataMap.put(
                EmbedBizTypeEnums.Fields.type,
                EmbedBizTypeEnums.EXPERIENCE_TASK_PATTERN.getType()
        );

        metadataMap.put(
                EXPERIENCE_ID,
                String.valueOf(
                        entity.getId()
                )
        );

        metadataMap.put(
                AGENT_ID,
                StrUtil.nullToEmpty(
                        entity.getAgentId()
                )
        );

        TextSegment segment =
                TextSegment.textSegment(
                        content,
                        new Metadata(
                                metadataMap
                        )
                );

        String collectionName =
                buildCollectionName(entity.getAgentId());

        EmbeddingStore<TextSegment> store =
                embeddingStoreService.embeddingStore(
                        collectionName
                );

        String vectorId =
                store.add(
                        embedding,
                        segment
                );

        if (StrUtil.isBlank(vectorId)) {
            throw new IllegalStateException(
"Experience vector ID empty, experienceId="
                            + entity.getId()
            );
        }

        try {

            boolean updated =
                    aiAgentExperienceService.lambdaUpdate()
                            .eq(
                                    AiAgentExperienceEntity::getId,
                                    entity.getId()
                            )
                            .set(
                                    AiAgentExperienceEntity::getVectorId,
                                    vectorId
                            )
                            .set(
                                    AiAgentExperienceEntity::getStatus,
                                   YesNoEnum.YES.getCode()
                            )
                            .update();

            if (!updated) {
                throw new IllegalStateException(
"Experience database activation failed"
                );
            }

            entity.setVectorId(vectorId);
            entity.setStatus(YesNoEnum.YES.getCode());

        } catch (Exception e) {

            try {

                embeddingStoreService.delete(
                        collectionName,
                        List.of(vectorId)
                );

            } catch (Exception cleanupException) {

                log.error(
"Experience vector cleanup failed, experienceId={}, vectorId={}",
                        entity.getId(),
                        vectorId,
                        cleanupException
                );

                e.addSuppressed(cleanupException);
            }

            throw new IllegalStateException(
"Experience activation failed, experienceId="
                            + entity.getId(),
                    e
            );
        }

        log.info(
"Experience saved successfully, experienceId={}, vectorId={}",
                entity.getId(),
                vectorId
        );

    }

    @Override
    /** Activate the new record before deactivating and deleting the old index; compensation is best-effort. */
    public void update(
            AiAgentExperienceEntity oldEntity,
            AiAgentExperienceEntity newEntity,
            ExperienceExtractResultDTO extractResult
    ) {

        if (oldEntity == null
                || newEntity == null
                || extractResult == null) {
            throw new IllegalArgumentException(
"Experience evolution parameters invalid"
            );
        }

        save(newEntity, extractResult);

        boolean oldDisabled =
                aiAgentExperienceService.lambdaUpdate()
                        .eq(
                                AiAgentExperienceEntity::getId,
                                oldEntity.getId()
                        )
                        .eq(
                                AiAgentExperienceEntity::getStatus,
                                YesNoEnum.YES.getCode()
                        )
                        .set(
                                AiAgentExperienceEntity::getStatus,
                                YesNoEnum.NO.getCode()
                        )
                        .update();

        if (!oldDisabled) {

            rollbackNewExperience(newEntity);

            throw new IllegalStateException(
"Old experience deactivation failed, experienceId="
                            + oldEntity.getId()
            );
        }

        oldEntity.setStatus(YesNoEnum.NO.getCode());

        if (StrUtil.isNotBlank(oldEntity.getVectorId())) {

            try {

                embeddingStoreService.delete(
                        buildCollectionName(oldEntity.getAgentId()),
                        List.of(oldEntity.getVectorId())
                );

            } catch (Exception e) {

                log.error(
"Old experience vector deletion failed, experienceId={}, vectorId={}",
                        oldEntity.getId(),
                        oldEntity.getVectorId(),
                        e
                );

                try {

                    boolean restored =
                            aiAgentExperienceService.lambdaUpdate()
                                    .eq(
                                            AiAgentExperienceEntity::getId,
                                            oldEntity.getId()
                                    )
                                    .set(
                                            AiAgentExperienceEntity::getStatus,
                                            YesNoEnum.YES.getCode()
                                    )
                                    .update();

                    if (!restored) {
                        throw new IllegalStateException(
"Old experience restore returned false"
                        );
                    }

                    oldEntity.setStatus(YesNoEnum.YES.getCode());

                } catch (Exception restoreException) {

                    log.error(
"Old experience restore failed, experienceId={}",
                            oldEntity.getId(),
                            restoreException
                    );

                    e.addSuppressed(restoreException);
                }

                try {
                    rollbackNewExperience(newEntity);
                } catch (Exception rollbackException) {
                    log.error(
"New experience rollback failed, experienceId={}",
                            newEntity.getId(),
                            rollbackException
                    );
                    e.addSuppressed(rollbackException);
                }

                throw new IllegalStateException(
"Experience evolution failed, oldExperienceId="
                                + oldEntity.getId(),
                        e
                );
            }
        }

        log.info(
"Experience evolved successfully, oldExperienceId={}, newExperienceId={}",
                oldEntity.getId(),
                newEntity.getId()
        );

    }

    private void rollbackNewExperience(
            AiAgentExperienceEntity entity
    ) {

        boolean disabled =
                aiAgentExperienceService.lambdaUpdate()
                        .eq(
                                AiAgentExperienceEntity::getId,
                                entity.getId()
                        )
                        .set(
                                AiAgentExperienceEntity::getStatus,
                                YesNoEnum.NO.getCode()
                        )
                        .update();

        if (!disabled) {
            throw new IllegalStateException(
"New experience rollback status update failed, experienceId="
                            + entity.getId()
            );
        }

        entity.setStatus(YesNoEnum.NO.getCode());

        if (StrUtil.isNotBlank(entity.getVectorId())) {

            embeddingStoreService.delete(
                    buildCollectionName(entity.getAgentId()),
                    List.of(entity.getVectorId())
            );
        }

        log.info(
"New experience rolled back, experienceId={}",
                entity.getId()
        );
    }

    @Override
    public List<ExperienceRecallDTO> recall(
            ExperienceTaskPatternDTO taskPattern,
            String originalQuery,
            String agentId,
            int maxResults,
            double minScore
    ) {

        String text =
                recallTextBuilder.build(
                        taskPattern,
                        originalQuery
                );

        if (StrUtil.isBlank(text)) {

            return List.of();
        }

        Embedding embedding =
                buildEmbedding(
                        text
                );

        if (embedding == null) {

            return List.of();
        }

        EmbeddingStore<TextSegment> store =
                embeddingStoreService.embeddingStore(
                        buildCollectionName(
                                agentId
                        )
                );

        Filter filter =
                metadataKey(
                        EmbedBizTypeEnums.Fields.type
                )
                        .isEqualTo(
                                EmbedBizTypeEnums.EXPERIENCE_TASK_PATTERN.getType()
                        );

        EmbeddingSearchRequest request =
                EmbeddingSearchRequest.builder()

                        .queryEmbedding(
                                embedding
                        )

                        .filter(
                                filter
                        )

                        .maxResults(
                                maxResults
                        )

                        .minScore(
                                minScore
                        )

                        .build();

        EmbeddingSearchResult<TextSegment> result =
                store.search(
                        request
                );

        if (result == null
                || CollUtil.isEmpty(
                result.matches()
        )) {

            return List.of();
        }

        return result.matches()
                .stream()

                .map(this::convert)

                .filter(Objects::nonNull)

                .toList();

    }

    @Override
    public List<ExperienceRecallDTO> recall(String query, String agentId, int maxResults, double minScore) {

        String text =  StrUtil.trim(query);

        if (StrUtil.isBlank(text)) {

            return List.of();
        }

        Embedding embedding =
                buildEmbedding(
                        text
                );

        if (embedding == null) {

            return List.of();
        }

        EmbeddingStore<TextSegment> store =
                embeddingStoreService.embeddingStore(
                        buildCollectionName(
                                agentId
                        )
                );

        Filter filter =
                metadataKey(
                        EmbedBizTypeEnums.Fields.type
                )
                        .isEqualTo(
                                EmbedBizTypeEnums.EXPERIENCE_TASK_PATTERN.getType()
                        );

        EmbeddingSearchRequest request =
                EmbeddingSearchRequest.builder()

                        .queryEmbedding(
                                embedding
                        )

                        .filter(
                                filter
                        )

                        .maxResults(
                                maxResults
                        )

                        .minScore(
                                minScore
                        )

                        .build();

        EmbeddingSearchResult<TextSegment> result =
                store.search(
                        request
                );

        if (result == null
                || CollUtil.isEmpty(
                result.matches()
        )) {

            return List.of();
        }

        return result.matches()
                .stream()

                .map(this::convert)

                .filter(Objects::nonNull)

                .toList();

    }

    @Override
    public void disable(AiAgentExperienceEntity entity) {

        if (entity == null || entity.getId() == null) {
            throw new IllegalArgumentException("经验不存在");
        }

        if (!YesNoEnum.YES.getCode().equals(entity.getStatus())) {
            throw new IllegalStateException("经验已经停用");
        }

        if (StrUtil.isBlank(entity.getVectorId())) {
            throw new IllegalStateException(
"有效经验缺少向量ID，experienceId=" + entity.getId()
            );
        }

        boolean updated =
                aiAgentExperienceService.lambdaUpdate()
                        .eq(
                                AiAgentExperienceEntity::getId,
                                entity.getId()
                        )
                        .eq(
                                AiAgentExperienceEntity::getStatus,
                                YesNoEnum.YES.getCode()
                        )
                        .set(
                                AiAgentExperienceEntity::getStatus,
                                YesNoEnum.NO.getCode()
                        )
                        .update();

        if (!updated) {
            throw new IllegalStateException(
"经验停用失败，experienceId=" + entity.getId()
            );
        }

        try {

            embeddingStoreService.delete(
                    buildCollectionName(entity.getAgentId()),
                    List.of(entity.getVectorId())
            );

        } catch (Exception e) {

            log.error(
"Experience vector deletion failed, experienceId={}, vectorId={}",
                    entity.getId(),
                    entity.getVectorId(),
                    e
            );

            throw new IllegalStateException(
"经验已标记停用，但向量删除失败，experienceId="
                            + entity.getId(),
                    e
            );
        }

        entity.setStatus(YesNoEnum.NO.getCode());

        log.info(
"Experience disabled successfully, experienceId={}, vectorId={}",
                entity.getId(),
                entity.getVectorId()
        );
    }

    private ExperienceRecallDTO convert(
            EmbeddingMatch<TextSegment> match
    ) {

        if (match == null
                || match.embedded() == null) {

            return null;
        }

        Metadata metadata =
                match.embedded()
                        .metadata();

        String experienceId =
                metadata.getString(
                        EXPERIENCE_ID
                );

        if (StrUtil.isBlank(
                experienceId
        )) {

            return null;
        }

        return ExperienceRecallDTO.builder()

                .experienceId(
                        Long.valueOf(
                                experienceId
                        )
                )

                .agentId(
                        metadata.getString(
                                AGENT_ID
                        )
                )

                .score(
                        match.score()
                )

                .build();

    }

    private String buildCollectionName(
            String agentId
    ) {

        return EXPERIENCE_COLLECTION_PREFIX
                + agentId;

    }

    private Embedding buildEmbedding(
            String text
    ) {

        DimensionAwareEmbeddingModel model =
                modelProvider.getEmbeddingModel(
                        null
                );

        if (model == null) {

            log.warn(
"Experience embedding model unavailable"
            );

            return null;
        }

        Response<Embedding> response =
                model.embed(
                        text
                );

        return response.content();

    }

}
