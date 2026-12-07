package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.adapter.toolkit.claude.ClaudeFixture.path;

import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import tanager.domain.history.ShellEnvironment;

/** 위치의 아래 이름(#389). */
class LocationTest {

    @TempDir
    Path tmp;

    @Test
    @EnabledOnOs(OS.WINDOWS) // Windows 에서만 Path.resolve 가 예약 문자를 거부한다
    @DisplayName("WSL 경로로는 되지만 앱이 도는 Windows 에서 경로가 되지 못하는 이름(* ? < > |)은 예외 없이 empty")
    void hostRejectedNameIsEmpty() {
        // given
        Location dir = new Location(path(new ShellEnvironment.Wsl("Ubuntu"), "/home/dev/.claude"), tmp);

        // when · then
        for (String name : new String[] {"1.0*", "f?x", "ac<me", "pi|pe"}) {
            assertThat(dir.child(name)).as(name).isEmpty();
        }
        assertThat(dir.child("ok")).isPresent();
    }
}
