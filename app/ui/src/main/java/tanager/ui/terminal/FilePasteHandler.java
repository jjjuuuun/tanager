package tanager.ui.terminal;

import com.jediterm.terminal.DefaultTerminalCopyPasteHandler;
import com.jediterm.terminal.TerminalCopyPasteHandler;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 터미널 붙여넣기의 클립보드 읽기(#384). 글자가 있으면 지금처럼 글자고, 글자가 없고 파일 목록(탐색기에서 복사한 파일)이 있으면 그 경로들을 창의 셸 형식으로
 * 바꾼 글자다. 넣는 일(bracketed paste · 줄바꿈 처리)은 JediTerm 의 붙여넣기가 그대로 한다 — Ctrl+Shift+V · Shift+Insert · 메뉴 ·
 * 우클릭이 모두 여기를 거친다. 복사와 가운데 클릭(선택 영역) 붙여넣기는 JediTerm 기본 처리기가 한다.
 */
final class FilePasteHandler implements TerminalCopyPasteHandler {
    private static final System.Logger LOG = System.getLogger(FilePasteHandler.class.getName());
    private static final Function<List<Path>, Optional<String>> NO_SHELL = _ -> Optional.empty();

    private final TerminalCopyPasteHandler text = new DefaultTerminalCopyPasteHandler();
    private final Supplier<Clipboard> clipboard;
    // 창이 위젯을 만들 때 단다. 셸을 모르면(기동 중 · 선택 화면) 그 함수가 empty 라 넣지 않는다. EDT 에서 쓰고 읽는다
    private Function<List<Path>, Optional<String>> files = NO_SHELL;

    /** @param clipboard 읽을 클립보드(보통 시스템 클립보드). 부를 때마다 묻는다 */
    FilePasteHandler(Supplier<Clipboard> clipboard) {
        this.clipboard = Objects.requireNonNull(clipboard, "clipboard");
    }

    /** 파일 경로들을 넣을 글자로 바꾸는 함수. 비면 넣지 않는다. */
    void filesAs(Function<List<Path>, Optional<String>> format) {
        this.files = Objects.requireNonNull(format, "format");
    }

    @Override
    public void setContents(String content, boolean useSystemSelection) {
        text.setContents(content, useSystemSelection);
    }

    // JediTerm 계약: 넣을 것이 없으면 null
    @Override
    public String getContents(boolean useSystemSelection) {
        if (useSystemSelection) {
            return text.getContents(true);
        }
        return read(clipboard.get()).orElse(null);
    }

    private Optional<String> read(Clipboard from) {
        try {
            if (from.isDataFlavorAvailable(DataFlavor.stringFlavor)) {
                return Optional.ofNullable((String) from.getData(DataFlavor.stringFlavor));
            }
            if (from.isDataFlavorAvailable(DataFlavor.javaFileListFlavor)) {
                List<Path> paths = CopiedFiles.read(from.getContents(null));
                return paths.isEmpty() ? Optional.empty() : files.apply(paths);
            }
        } catch (UnsupportedFlavorException | IOException | IllegalStateException e) {
            // 다른 프로그램이 클립보드를 잡고 있으면 IllegalStateException — 이번 붙여넣기는 건너뛴다
            LOG.log(System.Logger.Level.DEBUG, "클립보드를 읽지 못했다", e);
        }
        return Optional.empty();
    }
}
