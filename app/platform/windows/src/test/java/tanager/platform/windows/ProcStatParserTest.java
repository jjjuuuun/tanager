package tanager.platform.windows;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.monitor.CpuTicks;

/** WSL {@code /proc/stat} 첫 줄 읽기(FR-MON-02, #295). */
class ProcStatParserTest {

    @Test
    @DisplayName("WSL 스크립트 출력(stat 첫 줄 + meminfo + df)에서 앞 8칸 합과 idle + iowait 를 읽는다 — guest 칸은 빼고")
    void parsesScriptOutput() {
        // given
        String output = MeminfoParserTest.fixture("wsl-ubuntu-24.04-stat.txt");

        // when / then: 25838+0+13442+2851349+1121+0+1830+0 · 2851349+1121
        assertThat(ProcStatParser.parse(output)).contains(new CpuTicks(2_893_580L, 2_852_470L));
    }

    @Test
    @DisplayName("칸이 넷(user · nice · system · idle)뿐인 오래된 형식도 읽는다")
    void oldFormat() {
        assertThat(ProcStatParser.parse("cpu 10 0 5 85\n")).contains(new CpuTicks(100, 85));
    }

    @Test
    @DisplayName("cpu 줄이 없거나 칸이 모자라거나 숫자가 아니면 비어 있다 — cpu0 같은 코어 줄은 보지 않는다")
    void unreadable() {
        assertThat(ProcStatParser.parse("MemTotal: 10 kB\n")).isEmpty();
        assertThat(ProcStatParser.parse("cpu 1 2 3\n")).isEmpty();
        assertThat(ProcStatParser.parse("cpu 1 x 3 4\n")).isEmpty();
        assertThat(ProcStatParser.parse("cpu0 1 2 3 4\n")).isEmpty();
        assertThat(ProcStatParser.parse("")).isEmpty();
    }
}
