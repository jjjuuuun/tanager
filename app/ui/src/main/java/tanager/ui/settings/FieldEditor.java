package tanager.ui.settings;

import java.util.Optional;
import javax.swing.JComponent;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.JsonValue;

/**
 * 설정 항목 하나의 컨트롤(#274). 항목 종류마다 하나({@link FieldEditors}). 사용자가 값을 바꾸면 {@link Sink} 로 알리고, 설정이 바뀌면 {@link #show} 로
 * 값을 맞춘다 — 맞출 때는 알리지 않는다. EDT 에서만 쓴다.
 */
interface FieldEditor {

    /** 행 오른쪽에 놓을 컨트롤. */
    JComponent component();

    /** 지금 설정의 값을 보인다. 편집 중인 글자는 값이 같으면 건드리지 않는다. */
    void show(AppConfig config);

    /** 지금 보이는 값(테스트 · 진단용). 정하지 않은 값이면 비어 있다. */
    Optional<JsonValue> shown();

    /** 편집기가 행에 알리는 길. */
    interface Sink {
        /** {@code key} 에 값을 쓴다(비면 지운다). 행이 검사한 뒤 쓴다. */
        void submit(ConfigPath key, Optional<JsonValue> value);

        /** 쓰지 않고 칸에 알린다. */
        void warn(String message);

        /** 색 구성표 카드 미리 보기(비면 끝). */
        void preview(Optional<String> schemeId);
    }
}
