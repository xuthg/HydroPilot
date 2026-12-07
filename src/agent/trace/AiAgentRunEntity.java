/*
 * Relational record of the run, execution evidence, evaluation metrics, and experience association.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.entity;

import lombok.Data;
import lombok.EqualsAndHashCode;
import com.baomidou.mybatisplus.annotation.*;
import com.baomidou.mybatisplus.extension.activerecord.Model;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("ai_agent_run")
@EqualsAndHashCode(callSuper = true)
public class AiAgentRunEntity extends Model<AiAgentRunEntity> {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String runId;
    private String agentId;
    private String parentRunId;
    private String agentType;
    private String conversationId;
    private String userQuestion;
    private String finalAnswer;
    private String modelName;
    private String status;
    private String traceJson;
    private Integer toolCallCount;
    private Integer toolSuccessCount;
    private Integer toolFailedCount;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Long durationMs;
    private String errorMessage;
    private BigDecimal missionSuccessScore;
    private BigDecimal workflowComplianceScore;
    private BigDecimal decisionTraceabilityScore;
    private BigDecimal riskIdentificationScore;
    private BigDecimal decisionReliabilityScore;
    private BigDecimal overallScore;
    private String judgeReason;
    private String feedbackType;
    private String feedbackContent;
    private Boolean usedExperience;
    private Long experienceId;
    private BigDecimal experienceConsistencyScore;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    @TableField(fill = FieldFill.UPDATE)
    private LocalDateTime updateTime;
}
