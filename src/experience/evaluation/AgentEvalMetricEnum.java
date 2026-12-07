/*
 * Defines the original five core assessment metrics and their fixed weights. Experience consistency is assessed separately.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.constant;

import lombok.Getter;
import lombok.AllArgsConstructor;
import java.math.BigDecimal;

@Getter
@AllArgsConstructor
public enum AgentEvalMetricEnum {
    MISSION_SUCCESS("MISSION_SUCCESS", "missionSuccessScore", "任务达成率", new BigDecimal("0.25")),
    WORKFLOW_COMPLIANCE("WORKFLOW_COMPLIANCE", "workflowComplianceScore", "业务规范符合率", new BigDecimal("0.20")),
    DECISION_TRACEABILITY("DECISION_TRACEABILITY", "decisionTraceabilityScore", "决策可追溯率", new BigDecimal("0.25")),
    RISK_IDENTIFICATION("RISK_IDENTIFICATION", "riskIdentificationScore", "风险识别能力", new BigDecimal("0.15")),
    DECISION_RELIABILITY("DECISION_RELIABILITY", "decisionReliabilityScore", "决策可信度", new BigDecimal("0.15"));
    private final String code;
    private final String fieldName;
    private final String displayName;
    private final BigDecimal weight;
}
