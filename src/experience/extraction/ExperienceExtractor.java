package cn.codeluo.swcbs.aigc.support.executor.experience;

import cn.codeluo.swcbs.aigc.dto.ExperienceExtractResultDTO;
import cn.codeluo.swcbs.aigc.entity.AiAgentRunEntity;

public interface ExperienceExtractor {
    ExperienceExtractResultDTO extract(AiAgentRunEntity run);
}
