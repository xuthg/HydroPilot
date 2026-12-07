/*
 * Persistent domain-agent configuration, including the identifiers of bound resources, policy and experience enablement.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.baomidou.mybatisplus.extension.activerecord.Model;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_agent_single")
public class AiAgentSingleEntity extends Model<AiAgentSingleEntity> {

    @TableId(type = IdType.ASSIGN_ID)
    private Long singleAgentId;

    private String name;

    private String description;

    private String[] businessIds;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long skillId; // Configured policy (Skill) identifier.

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long waterNetId;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long dataBaseId;

    private String[] knowledgeId;

    private String[] modelIds;

    private String enable;

    private String isDefault;

    private String enableExperience; // Enable experience retrieval and learning.

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.UPDATE)
    private LocalDateTime updateTime;

}
