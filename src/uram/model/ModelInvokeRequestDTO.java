/*
 * Prepared HTTP request parts for a registered model.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;
import lombok.Builder;
import java.util.Map;

@Data
@Builder
public class ModelInvokeRequestDTO {
    private Map<String, Object> params;
    private Map<String, Object> body;
    private Map<String, String> headers;
}
