package tanager.archfixture.adapter.toolkit.fake;

import tanager.domain.history.ShellEnvironment;

/** 위반 픽스처: 도구함 어댑터가 환경 종류로 OS 경로를 고른다(#251). */
public final class BranchesOnEnvironment {
    String managed(ShellEnvironment env) {
        if (env instanceof ShellEnvironment.Wsl) {
            return "/etc/claude-code";
        }
        return env.equals(new ShellEnvironment.Windows()) ? "C:\\Program Files\\ClaudeCode" : "";
    }
}
