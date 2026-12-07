package cn.codeluo.swcbs.aigc.service;

import cn.codeluo.swcbs.aigc.dto.*;

public interface ModelDataAdapterService {
    AdaptResultDTO adapt(RuntimeRefDTO sourceMeta, Object sourceData, ModelFieldSchemaDTO targetInput);
}
