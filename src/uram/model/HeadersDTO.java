/*
 * Configured HTTP header name and value.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;

@Data
public class HeadersDTO {
    private String key;
    private Object value;
}
