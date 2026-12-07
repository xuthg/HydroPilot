/*
 * Relational experience content and lifecycle metadata, including the vector identifier and activation/lock states.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.entity;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.FieldNameConstants;
import com.baomidou.mybatisplus.annotation.*;
import com.baomidou.mybatisplus.extension.activerecord.Model;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("ai_agent_experience")
@EqualsAndHashCode(callSuper = true)
@FieldNameConstants
public class AiAgentExperienceEntity extends Model<AiAgentExperienceEntity> {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String sourceRunId;
    private String agentMode;
    private String agentId;
    private String taskPattern;
    private String experienceSummary;
    private String extractedJson;
    private BigDecimal sourceScore;
    private String vectorId;
    private String status;
    private String locked;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    @TableField(fill = FieldFill.UPDATE)
    private LocalDateTime updateTime;
}
