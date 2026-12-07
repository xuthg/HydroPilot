/*
 * Reference key, summary, schema and expiration of a professional model result.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.Map;

@Data
@Builder
public class ModelRuntimeResultDTO {

    private String resultKey;

    private Map<String, Object> summary;

    private Map<String, Object> schema;

    private LocalDateTime expireAt;
}
