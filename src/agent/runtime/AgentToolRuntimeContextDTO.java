/*
 * Carries the run identity and event-output context used by tool execution and visualization.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import cn.codeluo.swcbs.aigc.constant.AgentOutputMode;
import cn.codeluo.swcbs.aigc.constant.AgentTypeEnum;
import cn.codeluo.swcbs.aigc.dto.AiMessageResultDTO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.function.Consumer;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentToolRuntimeContextDTO {

    private String runId;

    private String parentRunId;

    private String agentId;

    private AgentTypeEnum agentType;

    private String agentName;

    private AgentOutputMode outputMode;

    private Consumer<AiMessageResultDTO> runtimeEventConsumer;
}
