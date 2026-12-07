/*
 * Stores structured runtime objects and retrieves their data and metadata by reference key.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.service;

import cn.codeluo.swcbs.aigc.constant.RuntimeRefType;
import cn.codeluo.swcbs.aigc.dto.RuntimeRefDTO;
import cn.codeluo.swcbs.aigc.support.executor.RuntimeRefSaveContext;

import java.time.Duration;
import java.util.Map;

public interface RuntimeRefStoreService {

    RuntimeRefDTO saveJson(
            RuntimeRefType refType,
            Object data,
            Map<String, Object> schema,
            Map<String, Object> summary,
            RuntimeRefSaveContext context,
            Duration ttl
    );

    Object getData(String refKey);

    RuntimeRefDTO getMeta(String refKey);

}
