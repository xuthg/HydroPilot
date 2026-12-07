/*
 * Original run status codes used in execution records and tool traces.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.constant;

import lombok.Getter;
import lombok.AllArgsConstructor;
import java.util.Objects;

@Getter
@AllArgsConstructor
public enum AgentRunStatusEnum {
    RUNNING("1", "运行中"), SUCCESS("2", "成功"), ERROR("3", "失败");
    private final String code;
    private final String desc;
    public static AgentRunStatusEnum of(String code) {
        if (code == null) { return null; }
        for (AgentRunStatusEnum value : values()) { if (Objects.equals(value.code, code)) { return value; } }
        return null;
    }
}
