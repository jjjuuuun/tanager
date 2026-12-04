package tanager.ui.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 붙여넣기: 글자가 없고 파일 목록이 있으면 경로를 넣는다(#384). 시스템 클립보드 대신 이 테스트의 클립보드를 쓴다. */
class FilePasteHandlerTest {
    private final Clipboard clipboard = new Clipboard("test");
    private final List<List<Path>> asked = new ArrayList<>();
    private final FilePasteHandler handler = new FilePasteHandler(() -> clipboard);

    private void formatAs(String text) {
        handler.filesAs(files -> {
            asked.add(files);
            return Optional.of(text);
        });
    }

    /** 탐색기가 복사한 것처럼 파일 목록(그리고 원하면 글자)을 주는 값. */
    private record Copied(List<File> files, Optional<String> text) implements Transferable {
        @Override
        public DataFlavor[] getTransferDataFlavors() {
            return text.isPresent()
                    ? new DataFlavor[] {DataFlavor.javaFileListFlavor, DataFlavor.stringFlavor}
                    : new DataFlavor[] {DataFlavor.javaFileListFlavor};
        }

        @Override
        public boolean isDataFlavorSupported(DataFlavor flavor) {
            return Arrays.asList(getTransferDataFlavors()).contains(flavor);
        }

        @Override
        public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
            if (DataFlavor.javaFileListFlavor.equals(flavor)) {
                return files;
            }
            if (DataFlavor.stringFlavor.equals(flavor) && text.isPresent()) {
                return text.get();
            }
            throw new UnsupportedFlavorException(flavor);
        }
    }

    @Test
    @DisplayName("파일 목록만 있으면 그 경로들을 창의 셸 형식으로 바꾼 글자를 넣는다")
    void filesOnlyArePastedAsPaths() {
        // given
        formatAs("/mnt/c/Users/me/a.txt");
        clipboard.setContents(new Copied(List.of(new File("C:\\Users\\me\\a.txt")), Optional.empty()), null);

        // when
        String pasted = handler.getContents(false);

        // then
        assertThat(pasted).isEqualTo("/mnt/c/Users/me/a.txt");
        assertThat(asked).containsExactly(List.of(Path.of("C:\\Users\\me\\a.txt")));
    }

    @Test
    @DisplayName("글자가 있으면 지금처럼 글자다 — 파일 목록이 같이 있어도 경로로 바꾸지 않는다")
    void textWins() {
        // given
        formatAs("PATHS");
        clipboard.setContents(new StringSelection("echo hi"), null);
        String plain = handler.getContents(false);
        clipboard.setContents(new Copied(List.of(new File("C:\\a.txt")), Optional.of("a.txt")), null);

        // when
        String both = handler.getContents(false);

        // then
        assertThat(plain).isEqualTo("echo hi");
        assertThat(both).isEqualTo("a.txt");
        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("경로로 바꿀 수 없거나(셸을 모름) 클립보드가 비면 넣을 것이 없다(null — JediTerm 이 아무것도 보내지 않는다)")
    void nothingToPaste() {
        // given: 바꾸는 함수를 달기 전(셸이 아직 뜨지 않음)
        clipboard.setContents(new Copied(List.of(new File("C:\\a.txt")), Optional.empty()), null);

        // when
        String unformatted = handler.getContents(false);
        Clipboard empty = new Clipboard("empty");
        String fromEmpty = new FilePasteHandler(() -> empty).getContents(false);

        // then
        assertThat(unformatted).isNull();
        assertThat(fromEmpty).isNull();
    }

    @Test
    @DisplayName("빈 파일 목록은 경로로 바꾸지 않는다")
    void emptyFileListIsNothing() {
        // given
        formatAs("PATHS");
        clipboard.setContents(new Copied(List.of(), Optional.empty()), null);

        // when · then
        assertThat(handler.getContents(false)).isNull();
        assertThat(asked).isEmpty();
    }

    /** 가운데 클릭(선택 영역)과 복사를 받는 JediTerm 기본 처리기 대역. */
    private static final class RecordingText implements com.jediterm.terminal.TerminalCopyPasteHandler {
        final List<String> calls = new ArrayList<>();

        @Override
        public void setContents(String content, boolean useSystemSelection) {
            calls.add("set " + content + " " + useSystemSelection);
        }

        @Override
        public String getContents(boolean useSystemSelection) {
            calls.add("get " + useSystemSelection);
            return "selected";
        }
    }

    @Test
    @DisplayName("가운데 클릭(선택 영역) 붙여넣기와 복사는 JediTerm 기본 처리기에 맡긴다 — 파일 목록을 경로로 바꾸지 않는다")
    void selectionAndCopyAreDelegated() {
        // given
        RecordingText text = new RecordingText();
        FilePasteHandler delegating = new FilePasteHandler(() -> clipboard, text);
        delegating.filesAs(files -> {
            asked.add(files);
            return Optional.of("PATHS");
        });
        clipboard.setContents(new Copied(List.of(new File("C:\\a.txt")), Optional.empty()), null);

        // when
        String selected = delegating.getContents(true);
        delegating.setContents("copied", false);

        // then
        assertThat(selected).isEqualTo("selected");
        assertThat(text.calls).containsExactly("get true", "set copied false");
        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("한 번 넣을 글자(끌어 놓은 경로)가 있으면 클립보드 대신 그것을 한 번만 준다")
    void onceTextIsUsedOnce() {
        // given
        clipboard.setContents(new StringSelection("echo hi"), null);
        handler.pasteOnce("/mnt/c/a.txt");

        // when
        String first = handler.getContents(false);
        String second = handler.getContents(false);

        // then
        assertThat(first).isEqualTo("/mnt/c/a.txt");
        assertThat(second).isEqualTo("echo hi");
    }

    @Test
    @DisplayName("한 번 넣을 글자는 지울 수 있다(붙여넣기 동작을 못 찾았을 때 다음 붙여넣기로 새지 않게)")
    void onceTextCanBeCleared() {
        // given
        clipboard.setContents(new StringSelection("echo hi"), null);
        handler.pasteOnce("/mnt/c/a.txt");

        // when
        handler.clearOnce();

        // then
        assertThat(handler.getContents(false)).isEqualTo("echo hi");
    }
}
