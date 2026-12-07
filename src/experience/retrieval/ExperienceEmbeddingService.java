package cn.codeluo.swcbs.aigc.service;

import cn.codeluo.swcbs.aigc.dto.*;
import cn.codeluo.swcbs.aigc.entity.AiAgentExperienceEntity;
import java.util.List;

public interface ExperienceEmbeddingService {
    void save(AiAgentExperienceEntity entity, ExperienceExtractResultDTO extractResult);
    void update(AiAgentExperienceEntity oldEntity, AiAgentExperienceEntity newEntity, ExperienceExtractResultDTO extractResult);
    List<ExperienceRecallDTO> recall(ExperienceTaskPatternDTO taskPattern, String originalQuery, String agentId, int maxResults, double minScore);
    List<ExperienceRecallDTO> recall(String query, String agentId, int maxResults, double minScore);
    void disable(AiAgentExperienceEntity entity);
}
