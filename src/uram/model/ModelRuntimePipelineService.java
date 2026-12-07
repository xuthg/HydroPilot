/*
 * Executes a configured professional model using a referenced input object.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.service;

import cn.codeluo.swcbs.aigc.dto.ModelLibraryDTO;
import cn.codeluo.swcbs.aigc.dto.ModelRuntimeResultDTO;
import cn.codeluo.swcbs.aigc.support.executor.SingleAgentRuntimeContext;

public interface ModelRuntimePipelineService {

    ModelRuntimeResultDTO execute(
            ModelLibraryDTO model,
            String inputKey,
            String inputPath,
            SingleAgentRuntimeContext context
    );

}
