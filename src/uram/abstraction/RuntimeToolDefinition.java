/*
 * Pairs the LLM-facing tool specification with the underlying execution callback.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.service.tool.ToolExecutor;

public record RuntimeToolDefinition(
        ToolSpecification specification,
        ToolExecutor executor
) {
}
