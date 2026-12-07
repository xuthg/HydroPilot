/*
 * Structured response expected from the experience-extraction LLM before conversion to the internal experience representation.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;
import java.util.List;

@Data
public class LlmExperienceExtractResponseDTO {
    private Boolean valuable;
    private ExperienceTaskPatternDTO taskPattern;
    private List<String> capabilityChain;
    private List<String> toolSequence;
    private List<ToolParameterGuidelineDTO> toolParameterGuidelines;
    private List<String> constraints;
    private List<String> antiPatterns;
    private String applicabilityConditions;
}
