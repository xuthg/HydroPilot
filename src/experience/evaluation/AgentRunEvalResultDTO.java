/*
 * Evaluation record containing normalized scores and the calculated overall score.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;
import java.math.BigDecimal;

@Data
public class AgentRunEvalResultDTO {
    private BigDecimal missionSuccessScore;
    private BigDecimal workflowComplianceScore;
    private BigDecimal decisionTraceabilityScore;
    private BigDecimal riskIdentificationScore;
    private BigDecimal decisionReliabilityScore;
    private BigDecimal experienceConsistencyScore;
    private BigDecimal overallScore;
    private String judgeReason;
    private String mainIssue;
    private String suggestion;
}
