/*
 * Common interface for a resource-category execution adapter and its agent-facing tool definitions.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import cn.codeluo.swcbs.aigc.constant.AiToolType;

import java.util.List;

public interface AiRuntimeToolExecutor<T> {

    AiToolType type();

    List<RuntimeToolDefinition> buildTools(T config, SingleAgentRuntimeContext context);
}
