/*
 * Builds a compact preview by limiting list samples and string lengths recursively.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.util;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class RuntimePreviewUtils {

    // Original sampling and truncation limits.
    private static final int PREVIEW_LIST_LIMIT = 10;
    private static final int PREVIEW_STRING_LIMIT = 300;

    private RuntimePreviewUtils() {
    }

    public static Map<String, Object> buildPreview(Map<String, Object> result) {
        if (result == null || result.isEmpty()) {
            return Map.of();
        }

        Map<String, Object> preview = new LinkedHashMap<>();

        for (Map.Entry<String, Object> entry : result.entrySet()) {
            preview.put(entry.getKey(), compactValue(entry.getValue()));
        }

        return preview;
    }

    public static Object compactValue(Object value) {
        if (value == null) {
            return null;
        }

        if (value instanceof CharSequence str) {
            String s = str.toString();
            return s.length() > PREVIEW_STRING_LIMIT
                    ? s.substring(0, PREVIEW_STRING_LIMIT) + "..."
                    : s;
        }

        if (value instanceof Map<?, ?> map) {
            Map<String, Object> compact = new LinkedHashMap<>();

            for (Map.Entry<?, ?> entry : map.entrySet()) {
                compact.put(String.valueOf(entry.getKey()), compactValue(entry.getValue()));
            }

            return compact;
        }

        if (value instanceof List<?> list) {
            return list.stream()
                    .limit(PREVIEW_LIST_LIMIT)
                    .map(RuntimePreviewUtils::compactValue)
                    .toList();
        }

        return value;
    }

}
