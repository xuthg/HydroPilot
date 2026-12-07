/*
 * Routes evaluated runs into new-experience formation or existing-experience reuse and evolution, subject to the original gating rules.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.service.impl;

import cn.codeluo.swcbs.aigc.constant.AgentRunStatusEnum;
import cn.codeluo.swcbs.aigc.dto.ExperienceEvolutionResultDTO;
import cn.codeluo.swcbs.aigc.dto.ExperienceExtractResultDTO;
import cn.codeluo.swcbs.aigc.entity.AiAgentExperienceEntity;
import cn.codeluo.swcbs.aigc.entity.AiAgentRunEntity;
import cn.codeluo.swcbs.aigc.service.*;
import cn.codeluo.swcbs.aigc.support.executor.experience.ExperienceExtractor;
import cn.codeluo.swcbs.common.core.constant.enums.YesNoEnum;
import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExperiencePipelineServiceImpl
        implements ExperiencePipelineService {

    private static final BigDecimal EXPERIENCE_CONSISTENCY_THRESHOLD =
            BigDecimal.valueOf(85);

    private final AiAgentRunService aiAgentRunService;

    private final ExperienceExtractor experienceExtractor;

    private final AiAgentExperienceService aiAgentExperienceService;

    private final ObjectMapper objectMapper;

    private final ExperienceEvolutionService experienceEvolutionService;

    private final ExperienceEmbeddingService experienceEmbeddingService;

    @Override
    public void handleEvaluatedRun(String runId) {

        try {

            AiAgentRunEntity run =
                    aiAgentRunService.lambdaQuery()
                            .eq(AiAgentRunEntity::getRunId, runId)
                            .one();

            if (run == null) {
                log.warn(
"Experience pipeline skipped, run not found, runId={}",
                        runId
                );
                return;
            }

            if (Boolean.TRUE.equals(run.getUsedExperience())) {

                handleExperienceUsedRun(run);

            } else {

                handleNewExperienceRun(run);
            }

        } catch (Exception e) {

            log.error(
"Experience pipeline failed, runId={}",
                    runId,
                    e
            );
        }
    }

    /** Evaluate consistency, respect activation and lock state, and apply the evolution decision. */
    private void handleExperienceUsedRun(AiAgentRunEntity run) {

        if (run.getExperienceId() == null) {

            log.warn(
"ExperienceId empty, runId={}",
                    run.getRunId()
            );

            return;
        }

        AiAgentExperienceEntity oldExperience =
                aiAgentExperienceService.getById(
                        run.getExperienceId()
                );

        if (oldExperience == null) {

            log.warn(
"Old experience not found, experienceId={}, runId={}",
                    run.getExperienceId(),
                    run.getRunId()
            );

            return;
        }

        if (!YesNoEnum.YES.getCode().equals(oldExperience.getStatus())) {

            log.info(
"Experience inactive, skip evolution, runId={}, experienceId={}",
                    run.getRunId(),
                    oldExperience.getId()
            );

            return;
        }

        if (YesNoEnum.YES.getCode().equals(oldExperience.getLocked())) {

            log.info(
"Experience locked, skip automatic evolution, runId={}, experienceId={}",
                    run.getRunId(),
                    oldExperience.getId()
            );

            return;
        }

        if (experienceReuseSuccess(run)) {

            log.info(
"Experience reused successfully, skip evolution, runId={}, experienceId={}, consistency={}",
                    run.getRunId(),
                    run.getExperienceId(),
                    run.getExperienceConsistencyScore()
            );

            return;
        }

        log.info(
"Experience consistency low, start evolution, runId={}, experienceId={}, consistency={}",
                run.getRunId(),
                run.getExperienceId(),
                run.getExperienceConsistencyScore()
        );

        ExperienceEvolutionResultDTO evolutionResult =
                experienceEvolutionService.evolve(
                        run,
                        oldExperience
                );

        if (evolutionResult == null
                || !Boolean.TRUE.equals(
                evolutionResult.getNeedEvolution()
        )) {

            log.info(
"Experience evolution skipped, runId={}, reason={}",
                    run.getRunId(),
                    evolutionResult == null
                            ? ""
                            : evolutionResult.getReason()
            );

            return;
        }

        ExperienceExtractResultDTO newExperience =
                evolutionResult.getExperience();

        if (newExperience == null
                || !Boolean.TRUE.equals(
                newExperience.getValuable()
        )) {

            log.info(
"Evolution result not valuable, skip save, runId={}",
                    run.getRunId()
            );

            return;
        }

        AiAgentExperienceEntity latestExperience =
                aiAgentExperienceService.getById(
                        oldExperience.getId()
                );

        if (latestExperience == null
                || !YesNoEnum.YES.getCode().equals(
                latestExperience.getStatus()
        )
                || YesNoEnum.YES.getCode().equals(
                latestExperience.getLocked()
        )) {

            log.info(
"Experience no longer eligible for evolution, runId={}, experienceId={}",
                    run.getRunId(),
                    oldExperience.getId()
            );

            return;
        }

        AiAgentExperienceEntity newEntity =
                buildExperienceEntity(
                        run,
                        newExperience
                );

        aiAgentExperienceService.save(newEntity);

        experienceEmbeddingService.update(
                oldExperience,
                newEntity,
                newExperience
        );

        log.info(
"Experience evolved successfully, oldExperienceId={}, newExperienceId={}",
                oldExperience.getId(),
                newEntity.getId()
        );
    }

    /** Apply the original admission gate, extract reusable experience, then persist and index it. */
    private void handleNewExperienceRun(
            AiAgentRunEntity run
    ) {

        if (!shouldLearn(run)) {

            log.info(
"Skip experience learning, runId={}, score={}",
                    run.getRunId(),
                    run.getOverallScore()
            );

            return;
        }

        ExperienceExtractResultDTO extractResult =
                experienceExtractor.extract(
                        run
                );

        if (extractResult == null
                || !Boolean.TRUE.equals(
                extractResult.getValuable()
        )) {

            log.info(
"No valuable experience extracted, runId={}",
                    run.getRunId()
            );

            return;
        }

        AiAgentExperienceEntity entity =
                buildExperienceEntity(
                        run,
                        extractResult
                );

        aiAgentExperienceService.save(
                entity
        );

        experienceEmbeddingService.save(
                entity,
                extractResult
        );

        log.info(
"New experience saved, runId={}, experienceId={}",
                run.getRunId(),
                entity.getId()
        );

    }

    /** The supplied implementation checks the experience-consistency threshold of 85 only. */
    private boolean experienceReuseSuccess(
            AiAgentRunEntity run
    ) {

        if (run == null
                || run.getExperienceConsistencyScore() == null) {

            return false;
        }

        if (run.getExperienceConsistencyScore()
                .compareTo(
                        BigDecimal.ZERO
                ) < 0) {

            return false;
        }

        return run.getExperienceConsistencyScore()
                .compareTo(
                        EXPERIENCE_CONSISTENCY_THRESHOLD
                ) >= 0;

    }

    /** Require at least three calls, successful execution, and overall score of at least 85. */
    private boolean shouldLearn(
            AiAgentRunEntity run
    ) {

        if (run == null) {
            return false;
        }

        if (run.getToolCallCount() == null
                || run.getToolCallCount() < 3) {

            return false;
        }

        if (!AgentRunStatusEnum.SUCCESS
                .getCode()
                .equals(
                        run.getStatus()
                )) {

            return false;
        }

        if (run.getOverallScore() == null
                || run.getOverallScore()
                .compareTo(
                        EXPERIENCE_CONSISTENCY_THRESHOLD
                ) < 0) {

            return false;
        }

        return true;

    }

    private AiAgentExperienceEntity buildExperienceEntity(
            AiAgentRunEntity run,
            ExperienceExtractResultDTO extractResult
    ) {

        AiAgentExperienceEntity entity =
                new AiAgentExperienceEntity();

        entity.setStatus(YesNoEnum.NO.getCode());

        entity.setSourceRunId(
                run.getRunId()
        );

        entity.setAgentId(
                run.getAgentId()
        );

        entity.setAgentMode(
                run.getAgentType()
        );

        entity.setTaskPattern(
                extractResult
                        .getTaskPattern()
                        .getName()
        );

        entity.setExperienceSummary(
                extractResult.getExperienceSummary()
        );

        entity.setSourceScore(
                run.getOverallScore()
        );

        try {

            entity.setExtractedJson(
                    objectMapper.writeValueAsString(
                            extractResult
                    )
            );

        } catch (Exception e) {

            throw new IllegalStateException(
"Serialize experience failed",
                    e
            );

        }

        return entity;

    }

}
