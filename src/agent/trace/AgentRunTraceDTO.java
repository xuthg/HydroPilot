/*
 * Ordered execution evidence for one tool invocation, including arguments, result, status, elapsed time, and redundancy flag.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.dto;

import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentRunTraceDTO {
    private Integer index;
    private String toolId;
    private String toolName;
    private String args;
    private String result;
    private String status;
    private Long durationMs;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private String errorMessage;
    private Boolean redundant;
}
