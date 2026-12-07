/*
 * Identifier, similarity score, and agent identifier of a recalled experience.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExperienceRecallDTO {
    private Long experienceId;
    private Double score;
    private String agentId;
}
