package tanager.archfixture.adapter.toolkit.claude;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** 위반 픽스처: 같은 패키지라도 사용률 연결이 아닌 클래스는 쓰지 못한다(FR-TK-07). */
public final class OtherClaudeWriter {
    void save(Path settings) throws IOException {
        Files.writeString(settings, "{}");
    }
}
