/*
 * Registered model metadata, HTTP request configuration and declared input/output contracts.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;

import java.util.List;

@Data
public class ModelLibraryDTO {

    private Long id;

    private String name;

    private String toolName;

    private String description;

    private String category;

    private String apiUrl;

    private String type;

    private String httpMethod;

    private List<HeadersDTO> headers;

    private List<ParamAndBodyDTO>  params;

    private List<ParamAndBodyDTO> body;

    private List<ModelFieldSchemaDTO> inputs;

    private List<OutputFieldDTO> outputs;

}
