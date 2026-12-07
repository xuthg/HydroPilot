/*
 * Holds bound resources, policy content, experience context and the current run context.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.support.executor;

import cn.codeluo.swcbs.aigc.constant.AgentOutputMode;
import cn.codeluo.swcbs.aigc.dto.AgentExperienceContextDTO;
import cn.codeluo.swcbs.aigc.dto.AiMessageResultDTO;
import cn.codeluo.swcbs.aigc.dto.ChatMessageDTO;
import cn.codeluo.swcbs.aigc.entity.*;
import dev.langchain4j.skills.Skills;
import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.function.Consumer;

@Data
@Builder
public class SingleAgentRuntimeContext {

    private ChatMessageDTO chatMessage;

    private AiAgentSingleEntity agent;

    private AiDataEntity dataEntity;

    private List<AiDatasetEntity> knowledgeDataset;

    private List<AiBusinessLibrary> businessLibraries;

    private List<AiSkillsEntity> skills;

    private Skills agentSkills;

    private List<AiModelLibrary> models;

    private AiKnowledgeGraphCanvasEntity waterNetGraph;

    private List<AiModelLibrary> allModels;

    private AgentExperienceContextDTO experienceContextDTO;

    private AgentToolRuntimeContextDTO toolRuntimeContext;

    public Consumer<AiMessageResultDTO> getRuntimeEventConsumer() {

        if (toolRuntimeContext == null) {
            return null;
        }

        AgentOutputMode outputMode =
                toolRuntimeContext.getOutputMode();

        if (outputMode == null
                || !outputMode.emitToolEvent()) {

            return null;
        }

        return toolRuntimeContext.getRuntimeEventConsumer();
    }
}
