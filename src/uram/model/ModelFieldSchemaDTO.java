/*
 * Declared field name, description, type, required flag, reference value and nested item schema.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;

import java.util.List;

@Data
public class ModelFieldSchemaDTO {

    private String name;

    private String description;

    private String type;

    private Boolean required;

    private Object reference;

    private List<ModelFieldSchemaDTO> itemSchema;

}
