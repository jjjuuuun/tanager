package tanager.ui.tabs;

import java.util.Objects;
import java.util.Optional;

/**
 * 탭에 보일 글자(#181, 제목 표시줄 시안 A). 자동 이름은 그 탭 포커스 창의 "셸 · 폴더" 로 셸 부분은 보조색, 폴더는 본문색이다. 사용자 이름은 한 톤 굵게
 * 보이고 cwd 를 따라가지 않는다.
 */
public sealed interface TabTitle {
    /** 화면 글자(말줄임 전). */
    String text();

    /** 굵게(사용자 이름). */
    boolean strong();

    /** 앞에서부터 보조색으로 칠할 글자 수. */
    int mutedLength();

    /** 마우스를 올렸을 때의 툴팁. {@code truncated} 는 탭에서 말줄임으로 잘렸는가. */
    Optional<String> tooltip(boolean truncated);

    /**
     * 포커스 창에서 만든 자동 이름.
     *
     * @param shell 셸 이름(bash · zsh · 프로파일 이름). 셸을 아직 모르면 앱 이름
     * @param folder cwd 의 마지막 이름(홈은 {@code ~}). 세션이 없으면 비어 있다
     */
    record Auto(String shell, Optional<String> folder) implements TabTitle {
        private static final String SEPARATOR = " · ";

        public Auto {
            Objects.requireNonNull(shell, "shell");
            Objects.requireNonNull(folder, "folder");
        }

        @Override
        public String text() {
            return folder.map(f -> shell + SEPARATOR + f).orElse(shell);
        }

        @Override
        public boolean strong() {
            return false;
        }

        // 폴더가 없으면 셸 이름이 곧 이름이라 본문색으로 둔다
        @Override
        public int mutedLength() {
            return folder.isPresent() ? shell.length() + SEPARATOR.length() : 0;
        }

        @Override
        public Optional<String> tooltip(boolean truncated) {
            return truncated ? Optional.of(text()) : Optional.empty();
        }
    }

    /** 사용자가 붙인 이름. {@code auto} 는 툴팁에 보인다. */
    record Named(String name, Auto auto) implements TabTitle {
        public Named {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(auto, "auto");
        }

        @Override
        public String text() {
            return name;
        }

        @Override
        public boolean strong() {
            return true;
        }

        @Override
        public int mutedLength() {
            return 0;
        }

        @Override
        public Optional<String> tooltip(boolean truncated) {
            return Optional.of(truncated ? name + " — " + auto.text() : auto.text());
        }
    }
}
