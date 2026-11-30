package tanager.ui.palette;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** 다른 모듈이 명령을 더하는 길을 보이는 테스트용 기여자(#275 확장 증명). */
final class TestCommandContributor implements CommandContributor {
    static final String ID = "test.beep";
    static final String LABEL = "삑 소리 내기";

    final List<String> ran = new ArrayList<>();

    @Override
    public List<PaletteCommand> commands() {
        return List.of(new PaletteCommand(ID, LABEL, List.of("beep"), Optional.of("F9"), () -> ran.add(ID)));
    }
}
