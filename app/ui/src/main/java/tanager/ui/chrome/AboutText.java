package tanager.ui.chrome;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import tanager.application.platform.OsInfo;
import tanager.ui.i18n.Messages;
import tanager.ui.i18n.Msg;

/** 정보 창의 글(#319): 버전과 OS 만. */
public final class AboutText {
    private AboutText() {}

    /** 빌드가 jar 매니페스트에 넣은 앱 버전(-Pversion). IDE · 테스트처럼 매니페스트가 없으면 비어 있다. */
    public static Optional<String> version() {
        return Optional.ofNullable(AboutText.class.getPackage().getImplementationVersion());
    }

    /** 보일 줄들. {@code version} 을 모르면 버전 줄을 뺀다. */
    public static List<String> lines(Messages messages, Optional<String> version, OsInfo os) {
        List<String> lines = new ArrayList<>();
        version.ifPresent(value -> lines.add(messages.text(Msg.ABOUT_VERSION, value)));
        String name = os.release().map(release -> os.name() + " " + release).orElse(os.name());
        lines.add(messages.text(Msg.ABOUT_OS, name, os.arch()));
        return List.copyOf(lines);
    }
}
