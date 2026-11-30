package tanager.ui.toolkit;

import tanager.domain.toolkit.ToolkitItem;

/**
 * 상세의 동작 버튼이 하는 일(FR-TK-06). 패널은 버튼만 그리고 일은 이 인터페이스에 맡긴다 — 실제 동작은 {@link ToolkitCommands}(#218).
 * {@link #NONE} 이면 버튼은 보이되 눌리지 않는다. EDT 에서 부른다.
 */
public interface ToolkitActions {

    /** 아무것도 하지 않는다 — 버튼을 끈 채 그린다. */
    ToolkitActions NONE = new ToolkitActions() {
        @Override
        public boolean canType(ToolkitItem item) {
            return false;
        }

        @Override
        public void typeIntoTerminal(ToolkitItem item) {}

        @Override
        public void openFile(ToolkitItem item) {}

        @Override
        public void copyPath(ToolkitItem item) {}
    };

    /** 지금 "터미널에 입력"을 누를 수 있는가(스킬 · 커맨드 · 포커스 창에 실행 중인 셸). 아니면 버튼을 끈다. */
    boolean canType(ToolkitItem item);

    /** 포커스 창의 터미널에 {@code /이름} 을 입력한다(스킬 · 커맨드만). */
    void typeIntoTerminal(ToolkitItem item);

    /** 원본 파일을 OS 편집기로 연다. */
    void openFile(ToolkitItem item);

    /** 원본 파일의 경로(그 환경의 표기)를 클립보드에 넣는다. */
    void copyPath(ToolkitItem item);
}
