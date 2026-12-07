/*
 * Original JSON parsing helpers for tool arguments and structured runtime values.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.util;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.experimental.UtilityClass;

import java.util.Collections;
import java.util.List;
import java.util.Map;

@UtilityClass
public class TransformUtils {

    private static final ObjectMapper mapper = new ObjectMapper();

    static {
        mapper.configure(JsonParser.Feature.ALLOW_UNQUOTED_FIELD_NAMES, true);
    }

    public static Object parseJsonAuto(String json) {
        try {

            if (json == null || json.trim().isEmpty()) {
                return json;
            }

            JsonNode node = mapper.readTree(json);

            if (node.isObject()) {
                return mapper.convertValue(node, Map.class);
            } else if (node.isArray()) {
                return mapper.convertValue(node, List.class);
            } else if (node.isTextual()) {
                return node.textValue();
            } else if (node.isInt()) {
                return node.intValue();
            } else if (node.isBigDecimal()) {
                return node.decimalValue();
            } else if (node.isDouble() || node.isFloat()) {
                return node.doubleValue();
            } else if (node.isBoolean()) {
                return node.booleanValue();
            } else if (node.isNull()) {
                return null;
            } else {
                return json; // fallback
            }

        } catch (Exception e) {

            return json;
        }
    }

    public static Map<String, Object> parseArgs(String json) {

        if (StrUtil.isBlank(json)) {
            return Collections.emptyMap();
        }

        try {
            return mapper.readValue(
                    json,
                    new TypeReference<Map<String, Object>>() {
                    }
            );
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }
    }

}
