/*
 * Associates a runtime object with its originating agent, conversation and task identifiers.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class RuntimeRefSaveContext {

    private String agentId;

    private String conversationId;

    private String taskId;
}
