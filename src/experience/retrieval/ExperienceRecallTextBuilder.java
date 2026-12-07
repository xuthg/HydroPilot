/*
 * Constructs the searchable text from a task pattern and, where supplied, the experience summary or original query.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor.experience;

import cn.codeluo.swcbs.aigc.dto.*;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import org.springframework.stereotype.Component;

@Component
public class ExperienceRecallTextBuilder {
    public String build(ExperienceExtractResultDTO extractResult) {
        if (extractResult == null) { return ""; }
        return build(extractResult.getTaskPattern(), extractResult.getExperienceSummary(), null);
    }
    public String build(ExperienceTaskPatternDTO taskPattern, String originalQuery) { return build(taskPattern, null, originalQuery); }
    private String build(ExperienceTaskPatternDTO taskPattern, String summary, String originalQuery) {
        if (taskPattern == null) { return ""; }
        StringBuilder builder = new StringBuilder();
        append(builder, "任务名称", taskPattern.getName());
        append(builder, "任务意图", taskPattern.getIntent());
        append(builder, "目标对象", taskPattern.getTargetType());
        append(builder, "结果类型", taskPattern.getResultType());
        if (CollUtil.isNotEmpty(taskPattern.getSemanticTags())) { append(builder, "语义标签", String.join("、", taskPattern.getSemanticTags())); }
        if (StrUtil.isNotBlank(summary)) { append(builder, "经验摘要", summary); }
        if (StrUtil.isNotBlank(originalQuery)) { append(builder, "用户描述", originalQuery); }
        return builder.toString();
    }
    private void append(StringBuilder builder, String key, String value) {
        if (StrUtil.isBlank(value)) { return; }
        builder.append(key).append("：").append(value).append("\n");
    }
}
