package tanager.domain.toolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.FileText.Encoding;
import tanager.domain.toolkit.FileText.Format;
import tanager.domain.toolkit.FileText.LineEnding;

/** 대화가 파일 하나에 한 변화(#374). */
class FileChangeTest {
    private static final WorkspacePath FILE = WorkspacePath.of(new ShellEnvironment.Wsl("Ubuntu"), "/home/user/a.txt")
            .value()
            .orElseThrow();

    private static Optional<byte[]> text(String text) {
        return Optional.of(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("이전과 지금을 줄로 비교하고 줄 수를 요약한다")
    void compares() {
        // when
        FileChange change = FileChange.between(text("a\nb\nc\n"), text("a\nB\nc\nd\n"));

        // then
        FileChange.Compared compared = (FileChange.Compared) change;
        assertThat(compared.diff().added()).isEqualTo(2);
        assertThat(compared.diff().removed()).isEqualTo(1);
        assertThat(compared.created()).isFalse();
        assertThat(compared.gone()).isFalse();
        assertThat(change.summary()).isEqualTo(ChangeSummary.counted(2, 1));
    }

    @Test
    @DisplayName("이전이 없으면 새로 만든 파일, 지금이 없으면 지운 파일로 비교한다")
    void createdAndGone() {
        // when
        FileChange created = FileChange.between(Optional.empty(), text("x\ny\n"));
        FileChange gone = FileChange.between(text("x\n"), Optional.empty());

        // then
        assertThat(created).isInstanceOfSatisfying(FileChange.Compared.class, c -> {
            assertThat(c.created()).isTrue();
            assertThat(c.gone()).isFalse();
        });
        assertThat(created.summary()).isEqualTo(ChangeSummary.counted(2, 0));
        assertThat(gone)
                .isInstanceOfSatisfying(
                        FileChange.Compared.class, c -> assertThat(c.gone()).isTrue());
        assertThat(gone.summary()).isEqualTo(ChangeSummary.counted(0, 1));
    }

    @Test
    @DisplayName("줄바꿈만 바뀌면 바뀐 줄은 없고 양쪽 줄바꿈 종류가 남는다")
    void lineEndingsOnly() {
        // when
        FileChange change = FileChange.between(text("a\r\nb\r\n"), text("a\nb\n"));

        // then
        assertThat(change).isInstanceOfSatisfying(FileChange.Compared.class, c -> {
            assertThat(c.diff().added() + c.diff().removed()).isZero();
            assertThat(c.before()).isEqualTo(new Format(LineEnding.CRLF, Encoding.UTF_8, true));
            assertThat(c.after()).isEqualTo(new Format(LineEnding.LF, Encoding.UTF_8, true));
        });
    }

    @Test
    @DisplayName("마지막 줄바꿈 · BOM 만 바뀌어도 바뀐 줄은 없고 양쪽 모양에 남는다. 없던 쪽 · 없는 쪽은 빈 모양이다")
    void finalNewlineAndBomOnly() {
        // when
        FileChange newline = FileChange.between(text("a\nb"), text("a\nb\n"));
        FileChange bom = FileChange.between(text("\uFEFFa\n"), text("a\n"));
        FileChange created = FileChange.between(Optional.empty(), text("a\n"));

        // then
        assertThat(newline).isInstanceOfSatisfying(FileChange.Compared.class, c -> {
            assertThat(c.diff().added() + c.diff().removed()).isZero();
            assertThat(c.before().finalNewline()).isFalse();
            assertThat(c.after().finalNewline()).isTrue();
        });
        assertThat(bom).isInstanceOfSatisfying(FileChange.Compared.class, c -> {
            assertThat(c.diff().added() + c.diff().removed()).isZero();
            assertThat(c.before().encoding()).isEqualTo(Encoding.UTF_8_BOM);
            assertThat(c.after().encoding()).isEqualTo(Encoding.UTF_8);
        });
        assertThat(created)
                .isInstanceOfSatisfying(
                        FileChange.Compared.class, c -> assertThat(c.before()).isEqualTo(Format.EMPTY));
    }

    @Test
    @DisplayName("어느 쪽이든 이진이면 이진 파일, 크면 큰 파일이다 — 이진이 먼저다")
    void binaryAndLarge() {
        // given
        Optional<byte[]> binary = Optional.of(new byte[] {0, 1, 2});
        Optional<byte[]> large = Optional.of(new byte[FileText.MAX_BYTES + 1]);
        Arrays.fill(large.get(), (byte) 'a');

        // when / then
        assertThat(FileChange.between(text("a"), binary)).isEqualTo(new FileChange.Binary());
        assertThat(FileChange.between(binary, Optional.empty())).isEqualTo(new FileChange.Binary());
        assertThat(FileChange.between(text("a"), large)).isEqualTo(new FileChange.TooLarge());
        assertThat(FileChange.between(large, binary)).isEqualTo(new FileChange.Binary());
        assertThat(new FileChange.Binary().summary()).isEqualTo(ChangeSummary.of(ChangeSummary.Kind.BINARY));
        assertThat(new FileChange.TooLarge().summary()).isEqualTo(ChangeSummary.of(ChangeSummary.Kind.TOO_LARGE));
        assertThat(new FileChange.NoSnapshot().summary()).isEqualTo(ChangeSummary.of(ChangeSummary.Kind.NO_SNAPSHOT));
    }

    @Test
    @DisplayName("근사 비교의 요약은 근사라고 남는다")
    void approximateSummary() {
        // given
        LineDiff diff = new LineDiff(List.of(new LineDiff.Line.Added(1, "x")), true);

        // when
        ChangeSummary summary = new FileChange.Compared(diff, false, false, Format.EMPTY, Format.EMPTY).summary();

        // then
        assertThat(summary).isEqualTo(ChangeSummary.approximate(1, 0));
        assertThat(summary.approximate()).isTrue();
        assertThat(ChangeSummary.counted(1, 0).approximate()).isFalse();
        assertThatThrownBy(() -> new ChangeSummary(ChangeSummary.Kind.BINARY, 0, 0, true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("요약은 음수가 될 수 없고, 숫자가 아닌 요약은 0 이다")
    void summaryInvariants() {
        assertThatThrownBy(() -> ChangeSummary.counted(-1, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ChangeSummary(ChangeSummary.Kind.BINARY, 1, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(ChangeSummary.of(ChangeSummary.Kind.BINARY).added()).isZero();
        assertThatThrownBy(() -> ChangeSummary.of(ChangeSummary.Kind.COUNTED))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("비교할 파일은 공급자 · 대화 · 파일을 모두 가진다")
    void changedFile() {
        // given
        TouchedFile touched = new TouchedFile(FILE, TouchedFile.Change.EDITED, true);

        // when
        ChangedFile file = new ChangedFile(new ProviderId("claude-code"), new ConversationId("c1"), touched);

        // then
        assertThat(file.file()).isEqualTo(touched);
        assertThatThrownBy(() -> new ChangedFile(new ProviderId("claude-code"), null, touched))
                .isInstanceOf(NullPointerException.class);
    }
}
