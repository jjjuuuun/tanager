package tanager.archfixture.adapter.toolkit.fake;

import tanager.domain.history.OsFamily;
import tanager.domain.history.ShellEnvironment;

/** 허용 픽스처: 도구함 어댑터가 환경의 OS 계열로 위치 표를 찾는다(#251). */
public final class UsesFamily {
    String key(ShellEnvironment env) {
        OsFamily family = env.family();
        return "managedDir." + family.id();
    }
}
