package tanager.archfixture.adapter.toolkit.claude;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** 허용 픽스처: 사용률 연결만 Claude Code 설정 · 상태줄 스크립트를 쓴다(#390, ADR-0025). */
public final class UsageLinkWriter {
    void link(Path settings) throws IOException {
        Files.writeString(settings, "{}");
    }
}
