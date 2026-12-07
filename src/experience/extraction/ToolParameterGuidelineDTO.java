/*
 * Reusable parameter-construction or invocation guidance for a named tool.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;

@Data
public class ToolParameterGuidelineDTO {
    private String toolName;
    private String guideline;
}
