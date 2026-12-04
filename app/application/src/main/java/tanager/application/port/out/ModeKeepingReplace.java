package tanager.application.port.out;

import tanager.domain.history.WorkspacePath;

/**
 * 그 환경 <b>안에서</b> 파일을 원자적으로 바꾸며 원래 파일의 권한(모드)을 지킨다(#390, ADR-0025). 앱이 그 파일시스템의 권한을 다룰 수 없을 때 — Windows
 * 앱이 {@code \\wsl.localhost} 의 파일을 바꿀 때 — 쓴다. {@link HostFiles#modeKeepingReplace()} 가 주고, 사용률 자동 연결만 쓴다.
 */
public interface ModeKeepingReplace {

    /** 이 파일을 이 방법으로 바꿀 수 있나. 순수 계산이다 — 명령을 띄우지 않고 VM 을 깨우지 않는다. */
    boolean handles(WorkspacePath target);

    /**
     * {@code target} 과 같은 폴더의 {@code temp} 에 {@code target} 의 권한을 입히고 {@code temp} 를 {@code target} 으로 원자적으로 옮긴다(rename).
     * 블로킹이다. 실패하면 false — {@code target} 은 그대로고 {@code temp} 는 남을 수 있다(부르는 쪽이 지운다). 예외를 던지지 않는다.
     */
    boolean replace(WorkspacePath target, WorkspacePath temp);

    /** 어느 파일도 다루지 않는다 — 앱이 권한을 직접 다루는 OS 와 테스트. */
    static ModeKeepingReplace none() {
        return None.INSTANCE;
    }

    /** {@link #none()}. */
    enum None implements ModeKeepingReplace {
        INSTANCE;

        @Override
        public boolean handles(WorkspacePath target) {
            return false;
        }

        @Override
        public boolean replace(WorkspacePath target, WorkspacePath temp) {
            return false;
        }
    }
}
