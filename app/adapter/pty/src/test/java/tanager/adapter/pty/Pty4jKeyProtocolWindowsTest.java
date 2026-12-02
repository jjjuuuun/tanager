package tanager.adapter.pty;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tanager.application.port.out.LaunchCommand;
import tanager.application.port.out.LaunchCommand.EnvNames;
import tanager.application.port.out.OutputCollector;
import tanager.application.port.out.TerminalSize;
import tanager.application.port.out.TerminalStream;

/**
 * 번들 ConPTY 가 키 시퀀스를 어떻게 다루는지(#329, ADR-0024). 프로토콜을 어떻게 구현할지가 여기에 기댄다 — pty4j 를 올릴 때 다시 본다. 우리가
 * 보내는 바이트는 ui 모듈의 ClaudeCodeKeysTest 가 검사한다.
 */
@Tag("windows")
@EnabledOnOs(OS.WINDOWS)
class Pty4jKeyProtocolWindowsTest {
    private static final Duration WAIT = Duration.ofSeconds(30);

    // 키 이벤트를 읽는 프로그램(PSReadLine 과 같은 길)
    private static final String READ_KEYS = """
            [Console]::Write('READY ')
            while ($true) {
              $k = [Console]::ReadKey($true)
              [Console]::Write('<' + $k.Key + ' ' + [int]$k.Modifiers + '>')
            }
            """;
    // VT 입력을 켠 프로그램(Claude Code · 최근 TUI). 받은 바이트를 16진수로 되돌려 준다
    private static final String READ_VT = """
            Add-Type -Namespace T -Name K -MemberDefinition '
              [DllImport("kernel32.dll")] public static extern IntPtr GetStdHandle(int n);
              [DllImport("kernel32.dll")] public static extern bool SetConsoleMode(IntPtr h, int m);'
            [void][T.K]::SetConsoleMode([T.K]::GetStdHandle(-10), 0x200)
            $e = [char]27
            [Console]::Write("$e[?u$e[>5uREADY ")
            $in = [Console]::OpenStandardInput()
            $b = New-Object byte[] 256
            while (($n = $in.Read($b, 0, 256)) -gt 0) {
              [Console]::Write('<' + [BitConverter]::ToString($b, 0, $n) + '>')
            }
            """;

    private final OutputCollector out = new OutputCollector();
    private Optional<TerminalStream> opened = Optional.empty();

    @AfterEach
    void close() {
        opened.ifPresent(stream -> {
            stream.close();
            await().atMost(WAIT)
                    .until(() -> stream.onExit().toCompletableFuture().isDone());
        });
    }

    private TerminalStream run(String script) {
        String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        LaunchCommand command = new LaunchCommand(
                List.of(WindowsShells.POWERSHELL, "-NoLogo", "-NoProfile", "-EncodedCommand", encoded),
                Optional.empty(),
                Map.of(),
                EnvNames.CASE_INSENSITIVE);
        TerminalStream stream = new Pty4jLauncher()
                .launch(command, TerminalSize.DEFAULT)
                .value()
                .orElseThrow();
        opened = Optional.of(stream);
        stream.subscribe(out);
        stream.start();
        // JediTerm 이 하는 DA1 답. 없으면 ConPTY 가 시작을 몇 초 미룬다(ADR-0007)
        stream.write("\u001b[?6c".getBytes(StandardCharsets.US_ASCII));
        await().atMost(WAIT).until(() -> out.text().contains("READY"));
        return stream;
    }

    private static byte[] bytes(String text) {
        return text.replace("^[", "\u001b")
                .replace("^?", "\u007f")
                .replace("^H", "\b")
                .replace("^_", "\u001f")
                .replace("^M", "\r")
                .getBytes(StandardCharsets.US_ASCII);
    }

    @Test
    @DisplayName("ConPTY 는 시작할 때 win32-input-mode(CSI ? 9001 h)를 켠다")
    void requestsWin32Input() {
        // when
        run(READ_KEYS);

        // then
        assertThat(out.text()).contains("\u001b[?9001h");
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({
        // win32-input-mode 의 Shift+Enter: PSReadLine 이 줄을 더한다(Modifiers 2 = Shift)
        "^[[13;28;13;1;16;1_^[[13;28;13;0;16;1_, <Enter 2>",
        "^M, <Enter 0>",
        "^?, <Backspace 0>",
        "^H, <Backspace 4>",
        "^[[Z, <Tab 2>",
        "^[p, <P 1>",
        // Alt+화살표는 ReadKey 가 건너뛴다(Alt+숫자패드 글자 입력과 겹쳐서) — 여기서 볼 수 없다
        "^[[1;6D, <LeftArrow 6>"
    })
    @DisplayName("키 이벤트를 읽는 프로그램에는 VT 바이트가 수식키까지 같은 키로 간다")
    void keyEvents(String sent, String expected) {
        // given
        TerminalStream stream = run(READ_KEYS);

        // when
        stream.write(bytes(sent));

        // then
        await().atMost(WAIT).until(() -> out.text().contains(expected));
    }

    @Test
    @DisplayName("프로그램이 낸 kitty 요청(CSI ? u · CSI > 5 u)은 그대로 터미널에 온다")
    void requestsPassThrough() {
        // when
        run(READ_VT);

        // then
        assertThat(out.text()).contains("\u001b[?u").contains("\u001b[>5u");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"^[[?0u, <1B-5B-3F-30-75>", "^[[13;2u, <1B-5B-31-33-3B-32-75>", "^[[99;5u, <1B-5B-39-39-3B-35-75>"})
    @DisplayName("터미널의 답과 kitty 키 바이트는 VT 입력 프로그램에 그대로 간다")
    void kittyBytesPassThrough(String sent, String expected) {
        // given
        TerminalStream stream = run(READ_VT);

        // when
        stream.write(bytes(sent));

        // then
        await().atMost(WAIT).until(() -> out.text().contains(expected));
    }
}
