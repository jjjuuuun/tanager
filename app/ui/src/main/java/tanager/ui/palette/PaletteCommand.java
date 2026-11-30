package tanager.ui.palette;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 명령 팔레트의 명령 하나(#275).
 *
 * @param id 겹치지 않는 이름(키 표의 동작이면 동작 id, SDD §8.2) — 최근 쓴 명령을 이 값으로 기억한다
 * @param label 화면 글자(지금 화면 언어)
 * @param aliases 이름 말고도 찾을 글자(대소문자 무시)
 * @param key 오른쪽에 보일 단축키
 * @param run 하는 일 — EDT 에서 부른다
 */
public record PaletteCommand(String id, String label, List<String> aliases, Optional<String> key, Runnable run) {
    public PaletteCommand {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(label, "label");
        aliases = List.copyOf(aliases);
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(run, "run");
    }
}
