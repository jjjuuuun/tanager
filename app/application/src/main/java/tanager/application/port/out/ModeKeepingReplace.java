package tanager.application.port.out;

import tanager.domain.history.WorkspacePath;

/**
 * 그 환경 <b>안에서</b> 파일을 원자적으로 바꾸며 원래 파일의 권한(모드)을 지킨다(#390, ADR-0025). 앱이 그 파일시스템의 권한을 다룰 수 없을 때 — Windows
 * 앱이 {@code \\wsl.localhost} 의 파일을 바꿀 때 — 쓴다. {@link HostFiles#modeKeepingReplace()} 가 주고, 사용률 자동 연결만 쓴다.
 *
 * <p>바꾸기 직전 비교도 그 환경 안에서 한다 — 앱 쪽에서 비교하면 비교와 바꾸기 사이에 명령 기동 시간(수 초)이 끼어, 그사이 다른 프로그램(Claude Code)이 쓴
 * 내용을 잃을 수 있다(#399 재리뷰 N1).
 */
public interface ModeKeepingReplace {

    /** 바꾸기 결과. */
    enum Outcome {
        /** 바꿨다 — 권한은 원래 파일의 것이다. */
        REPLACED,
        /** 대상이 처음 읽은 것과 달라졌다(다른 프로그램이 썼거나 지웠다) — 바꾸지 않았다. 나중에 다시 한다. */
        CHANGED,
        /** 그 환경에 필요한 도구가 없거나 권한을 복사하지 못했다 — 바꾸지 않았다. 안내만 한다. */
        UNSUPPORTED,
        /** 그 밖의 실패(명령을 띄우지 못함 · 시간 초과 · 옮기기 실패) — 대상은 그대로다. */
        FAILED
    }

    /** 이 파일을 이 방법으로 바꿀 수 있나. 순수 계산이다 — 명령을 띄우지 않고 VM 을 깨우지 않는다. */
    boolean handles(WorkspacePath target);

    /**
     * 그 환경 안에서 {@code target} 이 {@code original}(처음 읽은 바이트를 담은 임시 파일)과 같을 때만, {@code temp} 에 {@code target} 의 권한을
     * 입히고 {@code temp} 를 {@code target} 으로 원자적으로 옮긴다(rename). 세 파일은 같은 폴더에 있다. 블로킹이다. 임시 파일은 부르는 쪽이 지운다.
     * 예외를 던지지 않는다.
     */
    Outcome replace(WorkspacePath target, WorkspacePath temp, WorkspacePath original);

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
        public Outcome replace(WorkspacePath target, WorkspacePath temp, WorkspacePath original) {
            return Outcome.FAILED;
        }
    }
}
