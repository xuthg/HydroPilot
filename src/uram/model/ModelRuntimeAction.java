/*
 * Original category-level model actions and action-code resolution.
 * Selected HydroPilot source; see docs/source-inventory.md for provenance and scope.
 */
package cn.codeluo.swcbs.aigc.constant;

public enum ModelRuntimeAction {

    INSPECT_CONTRACT("inspect_contract"),
    BUILD_INPUT("build_input"),
    RUN("run");

    private final String code;

    ModelRuntimeAction(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    public static ModelRuntimeAction of(String code) {
        for (ModelRuntimeAction action : values()) {
            if (action.code.equalsIgnoreCase(code)) {
                return action;
            }
        }
        throw new IllegalArgumentException("不支持的模型运行时动作：" + code);
    }
}
