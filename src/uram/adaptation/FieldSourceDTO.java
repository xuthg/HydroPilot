/*
 * Describes a literal model input or an upstream runtime reference with optional extraction path and field mapping.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;

import java.util.Map;

@Data
public class FieldSourceDTO {

/**
     * literal / ref
     */
    /** Source discriminator: literal or ref. */
    private String type;

    /** Literal input value. */
    private Object value;

    /** Runtime reference key. */
    private String key;

    /** Mapping from the target model field name to the source data field name. */
    private Map<String, String> mapping;

    /** Optional dot-separated extraction path in the referenced object. */
    private String path;
}
