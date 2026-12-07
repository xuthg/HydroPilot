/*
 * Evaluates an agent run, normalizes metric scores, calculates a weighted overall score, and publishes an experience-processing event.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.service.impl;

import cn.codeluo.swcbs.aigc.constant.AgentEvalMetricEnum;
import cn.codeluo.swcbs.aigc.dto.AgentEvalSkillViewDTO;
import cn.codeluo.swcbs.aigc.dto.AgentExperienceContextDTO;
import cn.codeluo.swcbs.aigc.dto.AgentRunEvalResultDTO;
import cn.codeluo.swcbs.aigc.dto.LlmJudgeResultDTO;

import cn.codeluo.swcbs.aigc.entity.AiAgentRunEntity;
import cn.codeluo.swcbs.aigc.entity.AiAgentSingleEntity;
import cn.codeluo.swcbs.aigc.entity.AiSkillsEntity;
import cn.codeluo.swcbs.aigc.service.*;

import cn.codeluo.swcbs.aigc.support.executor.experience.AgentRunEvaluatedEvent;
import cn.codeluo.swcbs.common.core.constant.enums.YesNoEnum;
import cn.hutool.core.collection.CollUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class AgentRunEvaluatorServiceImpl implements AgentRunEvaluatorService {

    private final AiAgentRunService aiAgentRunService;
    private final AiSkillsService aiSkillsService;
    private final AiAgentSingleService aiAgentSingleService;
    private final AgentLlmJudgeService llmJudgeService;
    private final ApplicationEventPublisher applicationEventPublisher;

    @Override
    public void evaluate(String runId) {
        try {
            doEvaluate(runId);
        } catch (Exception e) {
            log.error("Agent run evaluate failed, runId={}", runId, e);
        }
    }

    private void doEvaluate(String runId) {
        AiAgentRunEntity run =
                aiAgentRunService.lambdaQuery()
                        .eq(
                                AiAgentRunEntity::getRunId,
                                runId
                        )
                        .one();

        if (run == null) {
            return;
        }

        AiAgentSingleEntity agent =
                aiAgentSingleService.getById(
                        run.getAgentId()
                );

        List<AiSkillsEntity> skillEntities =
                loadSkills(agent);

        List<AgentEvalSkillViewDTO> skills =
                toSkillViews(skillEntities);

        LlmJudgeResultDTO judgeResult =
                llmJudgeService.judge(
                        run,
                        skills
                );

        AgentRunEvalResultDTO result =
                buildResult(judgeResult);

        saveEvalResult(run, result);

        if (YesNoEnum.YES.getCode()
                .equals(
                        agent.getEnableExperience()
                )) {

            applicationEventPublisher.publishEvent(
                    new AgentRunEvaluatedEvent(runId)
            );
        }

    }

    private AgentRunEvalResultDTO buildResult(
            LlmJudgeResultDTO judge
    ) {

        AgentRunEvalResultDTO result =
                new AgentRunEvalResultDTO();

        result.setMissionSuccessScore(
                normalizeMetricScore(
                        judge.getMissionSuccessScore()
                )
        );

        result.setWorkflowComplianceScore(
                normalizeMetricScore(
                        judge.getWorkflowComplianceScore()
                )
        );

        result.setDecisionTraceabilityScore(
                normalizeMetricScore(
                        judge.getDecisionTraceabilityScore()
                )
        );

        result.setRiskIdentificationScore(
                normalizeMetricScore(
                        judge.getRiskIdentificationScore()
                )
        );

        result.setDecisionReliabilityScore(
                normalizeMetricScore(
                        judge.getDecisionReliabilityScore()
                )
        );

        result.setExperienceConsistencyScore(
                normalizeMetricScore(
                        judge.getExperienceConsistencyScore()
                )
        );

        result.setOverallScore(
                calculateOverall(result)
        );

        result.setJudgeReason(
                judge.getJudgeReason()
        );

        return result;
    }

    private void saveEvalResult(AiAgentRunEntity run,
                                AgentRunEvalResultDTO result) {

        aiAgentRunService.lambdaUpdate()
                .eq(
                        AiAgentRunEntity::getRunId,
                        run.getRunId()
                )
                .set(
                        AiAgentRunEntity::getMissionSuccessScore,
                        result.getMissionSuccessScore()
                )
                .set(
                        AiAgentRunEntity::getWorkflowComplianceScore,
                        result.getWorkflowComplianceScore()
                )
                .set(
                        AiAgentRunEntity::getDecisionTraceabilityScore,
                        result.getDecisionTraceabilityScore()
                )
                .set(
                        AiAgentRunEntity::getRiskIdentificationScore,
                        result.getRiskIdentificationScore()
                )
                .set(
                        AiAgentRunEntity::getDecisionReliabilityScore,
                        result.getDecisionReliabilityScore()
                )
                .set(
                        AiAgentRunEntity::getExperienceConsistencyScore,
                        result.getExperienceConsistencyScore()
                )
                .set(
                        AiAgentRunEntity::getOverallScore,
                        result.getOverallScore()
                )
                .set(
                        AiAgentRunEntity::getJudgeReason,
                        result.getJudgeReason()
                )
                .update();
    }

    /** Compute the weighted mean over applicable core metrics only. */
    private BigDecimal calculateOverall(
            AgentRunEvalResultDTO result
    ) {

        Map<AgentEvalMetricEnum, BigDecimal> scoreMap =
                Map.of(
                        AgentEvalMetricEnum.MISSION_SUCCESS,
                        result.getMissionSuccessScore(),

                        AgentEvalMetricEnum.WORKFLOW_COMPLIANCE,
                        result.getWorkflowComplianceScore(),

                        AgentEvalMetricEnum.DECISION_TRACEABILITY,
                        result.getDecisionTraceabilityScore(),

                        AgentEvalMetricEnum.RISK_IDENTIFICATION,
                        result.getRiskIdentificationScore(),

                        AgentEvalMetricEnum.DECISION_RELIABILITY,
                        result.getDecisionReliabilityScore()
                );

        List<AgentEvalMetricEnum> enabledMetrics =
                Arrays.stream(
                                AgentEvalMetricEnum.values()
                        )
                        .filter(metric -> {

                            BigDecimal score =
                                    scoreMap.get(metric);

                            return score != null
                                    && score.compareTo(
                                    BigDecimal.ZERO
                            ) >= 0;

                        })
                        .toList();

        if (enabledMetrics.isEmpty()) {
            return BigDecimal.ZERO;
        }

        BigDecimal totalWeight =
                enabledMetrics.stream()
                        .map(
                                AgentEvalMetricEnum::getWeight
                        )
                        .reduce(
                                BigDecimal.ZERO,
                                BigDecimal::add
                        );

        BigDecimal weightedScore =
                enabledMetrics.stream()
                        .map(metric ->
                                scoreMap.get(metric)
                                        .multiply(
                                                metric.getWeight()
                                        )
                        )
                        .reduce(
                                BigDecimal.ZERO,
                                BigDecimal::add
                        );

        return weightedScore.divide(
                totalWeight,
                2,
                RoundingMode.HALF_UP
        );
    }

    /** Map missing/negative scores to -1, cap scores at 100 and round to two decimal places. */
    private BigDecimal normalizeMetricScore(
            BigDecimal score
    ) {

        if (score == null) {
            return BigDecimal.valueOf(-1);
        }

        if (score.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.valueOf(-1);
        }

        if (score.compareTo(
                BigDecimal.valueOf(100)
        ) > 0) {
            return BigDecimal.valueOf(100);
        }

        return score.setScale(
                2,
                RoundingMode.HALF_UP
        );
    }

    private List<AiSkillsEntity> loadSkills(AiAgentSingleEntity agent) {
        if (agent == null || agent.getSkillId() == null) {
            return List.of();
        }

        return aiSkillsService.lambdaQuery()
                .eq(AiSkillsEntity::getSkillEnabled, YesNoEnum.YES.getCode())
                .eq(AiSkillsEntity::getSkillId, agent.getSkillId())
                .list();
    }

    private List<AgentEvalSkillViewDTO> toSkillViews(List<AiSkillsEntity> skills) {
        if (CollUtil.isEmpty(skills)) {
            return List.of();
        }

        return skills.stream()
                .map(skill -> AgentEvalSkillViewDTO.builder()
                        .skillId(skill.getSkillId())
                        .name(skill.getName())
                        .displayName(skill.getDisplayName())
                        .description(skill.getDescription())
                        .version(skill.getVersion())
                        .skillContent(skill.getSkillContent())
                        .build())
                .toList();
    }
}
