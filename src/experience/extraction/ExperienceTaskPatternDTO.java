/*
 * Abstract task identity, intent, object type, expected result type, semantic tags, and optional task attributes.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExperienceTaskPatternDTO {
    private String name;
    private String intent;
    private String targetType;
    private String resultType;
    @Builder.Default
    private List<String> semanticTags = new ArrayList<>();
    @Builder.Default
    private List<ExperienceTaskAttributeDTO> attributes = new ArrayList<>();
}
