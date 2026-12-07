package tanager.platform.windows;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 표준 출력 상한(#392) — 넘는 출력은 버리되 끝까지 읽어 자식 프로세스가 파이프에서 멈추지 않게 한다. */
class ProcessCommandRunnerBoundTest {

    @Test
    @DisplayName("상한까지만 담고 나머지는 읽어서 버린다")
    void readBounded_keepsPrefixAndDrains() throws IOException {
        // given
        ByteArrayInputStream in =
                new ByteArrayInputStream("0123456789".repeat(1000).getBytes());

        // when
        byte[] kept = ProcessCommandRunner.readBounded(in, 15);

        // then
        assertThat(new String(kept)).isEqualTo("012345678901234");
        assertThat(in.available()).isZero();
    }

    @Test
    @DisplayName("상한보다 짧으면 전부")
    void readBounded_short_all() throws IOException {
        assertThat(ProcessCommandRunner.readBounded(new ByteArrayInputStream("2.1.336".getBytes()), 64))
                .isEqualTo("2.1.336".getBytes());
    }
}
