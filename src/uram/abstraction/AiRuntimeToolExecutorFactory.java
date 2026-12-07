/*
 * Resolves the category-level executor by its registered resource type.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import cn.codeluo.swcbs.aigc.constant.AiToolType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class AiRuntimeToolExecutorFactory {

    private final List<AiRuntimeToolExecutor<?>> executors;

    @SuppressWarnings("unchecked")
    public <T> AiRuntimeToolExecutor<T> get(AiToolType type) {
        return (AiRuntimeToolExecutor<T>) executors.stream()
                .filter(executor -> executor.type() == type)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未找到工具执行器：" + type));
    }

}
