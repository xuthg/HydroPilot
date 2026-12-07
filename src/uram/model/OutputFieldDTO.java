/*
 * Declared output field metadata, including nested item schema and reference metadata.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;
import java.util.List;

@Data
public class OutputFieldDTO {
    private String name;
    private String description;
    private String type;
    private Object reference;
    private List<ModelFieldSchemaDTO> itemSchema;
}
