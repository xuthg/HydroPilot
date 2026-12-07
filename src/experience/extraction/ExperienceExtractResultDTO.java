/*
 * Structured result of experience extraction, including the reuse-value decision, task pattern, summary, and strategy.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;

@Data
public class ExperienceExtractResultDTO {
    private Boolean valuable = true;
    private ExperienceTaskPatternDTO taskPattern;
    private String experienceSummary;
    private ExperienceFactsDTO facts;
}
