package cn.codeluo.swcbs.aigc.service;

import cn.codeluo.swcbs.aigc.dto.*;
import cn.codeluo.swcbs.aigc.entity.AiAgentRunEntity;
import java.util.List;

public interface AgentLlmJudgeService {
    LlmJudgeResultDTO judge(AiAgentRunEntity run, List<AgentEvalSkillViewDTO> skills);
}
