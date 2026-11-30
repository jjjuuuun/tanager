package tanager.ui.palette;

import java.util.List;

/**
 * 명령 팔레트에 명령을 더하는 곳(#275). 메뉴 막대의 항목({@link MenuCommands})이 기본이고, 기능이 늘면 기여자를 하나 더해 목록에 넣는다 — 팔레트 코드는
 * 고치지 않는다. 팔레트를 열 때마다 부르므로 지금 키 표 · 상태로 만들면 된다. EDT 에서 부른다.
 */
@FunctionalInterface
public interface CommandContributor {

    /** 더할 명령들. */
    List<PaletteCommand> commands();
}
