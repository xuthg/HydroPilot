/*
 * Reference metadata for a stored runtime object; the complete data are accessed through the store.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import cn.codeluo.swcbs.aigc.constant.RuntimeRefType;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.Map;

@Data
@Builder
public class RuntimeRefDTO {

    private String refKey;

    private RuntimeRefType refType;

    private String agentId;

    private String conversationId;

    private String taskId;

    private String storageType;

    private String storageKey;

    private Map<String, Object> schema;

    private Map<String, Object> summary;

    private LocalDateTime expireAt;
}
