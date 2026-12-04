package tanager.domain.toolkit;

import java.util.Objects;

/**
 * 항목을 누가 가져다 놓았는가(FR-TK-02 확장, #389). 범위({@link ToolkitScope})가 "어느 설정 층인가"라면 출처는 "사람이 쓴 구성 파일인가, 계정에서 받아
 * 왔는가, 플러그인이 가져왔는가"다. 꺼진 플러그인의 항목은 보이되 쓰이지 않는다 — 가려짐({@link Shadowing})에 끼지 않는다.
 */
public sealed interface ToolkitOrigin {

    /** 지금 쓸 수 있는가. 꺼진 플러그인만 false. */
    boolean available();

    /** 사람이 둔 구성 파일 · 설정(기본). */
    record Config() implements ToolkitOrigin {
        @Override
        public boolean available() {
            return true;
        }
    }

    /** 계정(예 claude.ai)에서 내려받은 것. */
    record Account() implements ToolkitOrigin {
        @Override
        public boolean available() {
            return true;
        }
    }

    /**
     * 플러그인이 가져온 것.
     *
     * <p>불변식: {@code id} 는 앞뒤 공백을 벗긴 뒤 1~{@link ToolkitItem#MAX_NAME_CODE_POINTS} 코드 포인트, 제어 문자 없음.
     *
     * @param id 도구가 쓰는 플러그인 식별자(예 {@code formatter@acme})
     * @param enabled 켜져 있는가
     */
    record Plugin(String id, boolean enabled) implements ToolkitOrigin {
        public Plugin {
            Objects.requireNonNull(id, "id");
            id = id.strip();
            if (id.isEmpty() || Texts.codePoints(id) > ToolkitItem.MAX_NAME_CODE_POINTS || Texts.hasControl(id)) {
                throw new IllegalArgumentException(
                        "플러그인 식별자는 1~" + ToolkitItem.MAX_NAME_CODE_POINTS + " 코드 포인트, 제어 문자 없이");
            }
        }

        @Override
        public boolean available() {
            return enabled;
        }
    }
}
