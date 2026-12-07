/*
 * Persistent registry entry for a model, including its semantic description, endpoint and input/output contracts.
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
@TableName("ai_model_library")
public class AiModelLibrary extends Model<AiModelLibrary> {

    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;

    private String name;

    private String toolName;

    private String description;

    private String category;

    private String apiUrl;

    private String httpMethod;

    private String headers;

    private String params;

    private String body;

    private String type;

    private String inputJson;

    private String outputJson;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.UPDATE)
    private LocalDateTime updateTime;

}
