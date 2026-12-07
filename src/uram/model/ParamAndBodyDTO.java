/*
 * Configured parameter/body field name, value, description, and type.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;

@Data
public class ParamAndBodyDTO {
    private String key;
    private Object value;
    private String description;
    private String type;
}
