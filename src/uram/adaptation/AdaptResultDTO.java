/*
 * Result of matching a source export to a target model input, including the selected data and optional match metadata.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AdaptResultDTO {

    private Object data;
    private String exportName;
    private Double score;
}
