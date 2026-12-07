/*
 * Selected experience identifier and prompt context supplied to the domain agent.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;
import lombok.Builder;

@Data
@Builder
public class AgentExperienceContextDTO {
    private Long experienceId;
    private String experienceContext;
}
