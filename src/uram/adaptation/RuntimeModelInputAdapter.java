/*
 * Maps prepared model inputs onto configured HTTP headers, parameters, and body fields, with the original type conversions.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import cn.codeluo.swcbs.aigc.dto.*;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.util.*;

@Component
@RequiredArgsConstructor
public class RuntimeModelInputAdapter {
    private final ObjectMapper objectMapper;
    public ModelInvokeRequestDTO adapt(ModelLibraryDTO model, Map<String, Object> inputMap) {
        if (model == null) { throw new IllegalArgumentException("模型配置不能为空"); }
        if (inputMap == null) { inputMap = Collections.emptyMap(); }
        Map<String, String> headers = buildHeaders(model.getHeaders());
        Map<String, Object> params = new LinkedHashMap<>();
        Map<String, Object> body = new LinkedHashMap<>();
        String method = model.getHttpMethod() == null ? "" : model.getHttpMethod().trim().toUpperCase(Locale.ROOT);
        if ("GET".equals(method)) {
            fillParamsOrBody(model.getParams(), inputMap, params);
        } else if (Set.of("POST", "PUT", "PATCH").contains(method)) {
            if (CollUtil.isNotEmpty(model.getParams())) { fillParamsOrBody(model.getParams(), inputMap, params); }
            Map<String, Object> bodyInputMap = new LinkedHashMap<>(inputMap);
            for (String key : params.keySet()) { bodyInputMap.remove(key); }
            fillParamsOrBody(model.getBody(), bodyInputMap, body);
        } else { throw new IllegalArgumentException("不支持的模型请求方式：" + method); }
        return ModelInvokeRequestDTO.builder().headers(headers).params(params).body(body).build();
    }
    private Map<String, String> buildHeaders(List<HeadersDTO> headers) {
        Map<String, String> result = new LinkedHashMap<>();
        if (CollUtil.isEmpty(headers)) { return result; }
        for (HeadersDTO h : headers) {
            if (StrUtil.isBlank(h.getKey())) { continue; }
            result.put(h.getKey(), Objects.toString(h.getValue(), ""));
        }
        return result;
    }
    private void fillParamsOrBody(List<ParamAndBodyDTO> definitions, Map<String, Object> inputMap, Map<String, Object> target) {
        if (CollUtil.isEmpty(definitions)) { target.putAll(inputMap); return; }
        for (ParamAndBodyDTO def : definitions) {
            String key = def.getKey();
            if (StrUtil.isBlank(key)) { continue; }
            Object value = inputMap.get(key);
            target.put(key, value == null ? null : castValue(value, def.getType()));
        }
    }
    private Object castValue(Object value, String type) {
        if (value == null || StrUtil.isBlank(type)) { return value; }
        String t = type.trim().toLowerCase();
        try {
            if ("string".equals(t)) { return value.toString(); }
            if ("number".equals(t)) { if (value instanceof Number) { return value; } return new BigDecimal(value.toString()); }
            if ("boolean".equals(t)) { if (value instanceof Boolean) { return value; } return Boolean.valueOf(value.toString()); }
            if ("object".equals(t)) { return toJsonObject(value); }
            if ("array".equals(t)) { return toJsonArray(value); }
            return value;
        } catch (Exception e) { throw new IllegalArgumentException("字段类型转换失败，目标类型：" + type + "，当前值：" + value, e); }
    }
    private Map<String, Object> toJsonObject(Object value) throws JsonProcessingException {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((k, v) -> result.put(Objects.toString(k), v));
            return result;
        }
        if (value instanceof String str) { return objectMapper.readValue(str, new TypeReference<Map<String, Object>>() {}); }
        return objectMapper.convertValue(value, new TypeReference<Map<String, Object>>() {});
    }
    private List<Object> toJsonArray(Object value) throws JsonProcessingException {
        if (value instanceof List<?> list) { return new ArrayList<>(list); }
        if (value instanceof String str) { return objectMapper.readValue(str, new TypeReference<List<Object>>() {}); }
        if (value.getClass().isArray()) { return objectMapper.convertValue(value, new TypeReference<List<Object>>() {}); }
        throw new IllegalArgumentException("Array 类型字段必须是数组或JSON数组字符串");
    }
}
