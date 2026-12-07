/*
 * LLM decision on whether to revise an existing experience, supporting reason, and revised experience when applicable.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;

@Data
public class ExperienceEvolutionResultDTO {
    private Boolean needEvolution;
    private String reason;
    private ExperienceExtractResultDTO experience;
}
