package cn.codeluo.swcbs.aigc.service;

import cn.codeluo.swcbs.aigc.dto.ExperienceEvolutionResultDTO;
import cn.codeluo.swcbs.aigc.entity.*;

public interface ExperienceEvolutionService {
    ExperienceEvolutionResultDTO evolve(AiAgentRunEntity run, AiAgentExperienceEntity oldExperience);
}
