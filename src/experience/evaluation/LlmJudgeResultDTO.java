/*
 * Structured judge output containing five core metric scores, experience consistency, and a rationale.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;
import java.math.BigDecimal;

@Data
public class LlmJudgeResultDTO {
    private BigDecimal missionSuccessScore;
    private BigDecimal workflowComplianceScore;
    private BigDecimal decisionTraceabilityScore;
    private BigDecimal riskIdentificationScore;
    private BigDecimal decisionReliabilityScore;
    private String judgeReason;
    private BigDecimal experienceConsistencyScore;
}
