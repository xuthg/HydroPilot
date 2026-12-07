/*
 * Reusable execution strategy: capability chain, tool sequence, parameter guidance, constraints, anti-patterns, and applicability conditions.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;
import java.util.List;

@Data
public class ExperienceFactsDTO {
    private List<String> capabilities;
    private List<String> toolSequence;
    private List<ToolParameterGuidelineDTO> toolParameterGuidelines;
    private List<String> constraints;
    private List<String> avoidRules;
    private List<String> applicableConditions;
}
