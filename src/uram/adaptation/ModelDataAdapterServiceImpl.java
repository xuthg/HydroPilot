/*
 * Selects declared upstream exports by a deterministic structural score and extracts the selected export from the source object.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.service.impl;

import cn.codeluo.swcbs.aigc.dto.*;
import cn.codeluo.swcbs.aigc.service.ModelDataAdapterService;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ModelDataAdapterServiceImpl implements ModelDataAdapterService {
    private final ObjectMapper objectMapper;
    @Override
    public AdaptResultDTO adapt(RuntimeRefDTO sourceMeta, Object sourceData, ModelFieldSchemaDTO targetInput) {
        if (sourceMeta == null) { throw new IllegalArgumentException("sourceMeta不能为空"); }
        if (sourceData == null) { throw new IllegalArgumentException("sourceData不能为空"); }
        if (targetInput == null || StrUtil.isBlank(targetInput.getName())) { throw new IllegalArgumentException("targetInput不能为空"); }
        List<OutputFieldDTO> exports = parseExports(sourceMeta);
// No declared exports: pass through the original data.
        if (CollUtil.isEmpty(exports)) { return AdaptResultDTO.builder().data(sourceData).build(); }
        OutputFieldDTO bestExport = exports.stream().max(Comparator.comparingDouble(export -> score(export, targetInput))).orElse(null);
        if (bestExport == null) { return AdaptResultDTO.builder().data(sourceData).build(); }
        double score = score(bestExport, targetInput);
        if (score <= 0) { return AdaptResultDTO.builder().data(sourceData).build(); }
        Object extracted = extractExportData(sourceData, bestExport);
        if (extracted == null) { return AdaptResultDTO.builder().data(sourceData).build(); }
        return AdaptResultDTO.builder().data(extracted).exportName(bestExport.getName()).score(score).build();
    }
    private List<OutputFieldDTO> parseExports(RuntimeRefDTO meta) {
        Object exports = meta.getSchema() == null ? null : meta.getSchema().get("exports");
        if (exports == null) { return List.of(); }
        return objectMapper.convertValue(exports, new TypeReference<List<OutputFieldDTO>>() {});
    }
// Rule-based matching: type, name and child field overlap.
    private double score(OutputFieldDTO source, ModelFieldSchemaDTO target) {
        double score = 0;
        if (StrUtil.equalsIgnoreCase(source.getType(), target.getType())) { score += 3; }
        if (StrUtil.equalsIgnoreCase(source.getName(), target.getName())) { score += 3; }
        else if (normalizeFieldName(source.getName()).equals(normalizeFieldName(target.getName()))) { score += 2; }
        Set<String> sourceFields = fieldNames(source.getItemSchema());
        Set<String> targetFields = fieldNames(target.getItemSchema());
        for (String targetField : targetFields) {
            if (sourceFields.contains(targetField)) { score += 2; }
            else if (sourceFields.stream().anyMatch(s -> normalizeFieldName(s).equals(normalizeFieldName(targetField)))) { score += 1; }
        }
        return score;
    }
    private Set<String> fieldNames(List<ModelFieldSchemaDTO> fields) {
        if (CollUtil.isEmpty(fields)) { return Set.of(); }
        return fields.stream().map(ModelFieldSchemaDTO::getName).filter(StrUtil::isNotBlank).collect(Collectors.toSet());
    }
    private String findBestSourceField(List<ModelFieldSchemaDTO> sourceFields, ModelFieldSchemaDTO targetField) {
        for (ModelFieldSchemaDTO source : sourceFields) { if (StrUtil.equalsIgnoreCase(source.getName(), targetField.getName())) { return source.getName(); } }
        for (ModelFieldSchemaDTO source : sourceFields) { if (normalize(source.getName()).equals(normalize(targetField.getName()))) { return source.getName(); } }
        return null;
    }
    private Object extractExportData(Object sourceData, OutputFieldDTO export) {
        if (sourceData == null || export == null || StrUtil.isBlank(export.getName())) { throw new IllegalArgumentException("上游数据或输出字段无效"); }
        List<Object> matches = new ArrayList<>();
        findAllByKey(sourceData, export.getName(), matches);
        if (matches.isEmpty()) { throw new IllegalArgumentException("上游结果中未找到输出字段：" + export.getName()); }
        if (matches.size() > 1) { throw new IllegalArgumentException("上游结果中找到多个同名输出字段：" + export.getName() + "，无法确定唯一数据"); }
        return matches.get(0);
    }
    private void findAllByKey(Object data, String key, List<Object> matches) {
        if (data == null || StrUtil.isBlank(key)) { return; }
        if (data instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String currentKey = Objects.toString(entry.getKey(), "");
                if (key.equalsIgnoreCase(currentKey) || normalizeFieldName(key).equals(normalizeFieldName(currentKey))) { matches.add(entry.getValue()); }
                findAllByKey(entry.getValue(), key, matches);
            }
            return;
        }
        if (data instanceof List<?> list) { for (Object item : list) { findAllByKey(item, key, matches); } }
    }
    private String normalizeFieldName(String name) { return StrUtil.nullToEmpty(name).replace("_", "").replace("-", "").replace(" ", "").toLowerCase(); }
    private String normalize(String value) { return StrUtil.nullToEmpty(value).replace("_", "").replace("-", "").replace(" ", "").toLowerCase(); }
}
