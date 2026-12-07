/*
 * Agent policy content and skill metadata presented to the evaluation service.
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
public class AgentEvalSkillViewDTO {
    private Long skillId;
    private String name;
    private String displayName;
    private String description;
    private String version;
    private String skillContent;
}
