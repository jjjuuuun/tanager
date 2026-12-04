package tanager.ui.layout;

import java.awt.Point;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import javax.swing.TransferHandler;
import tanager.domain.history.WorkspacePath;
import tanager.ui.sidebar.FolderTransfer;
import tanager.ui.terminal.CopiedFiles;

/**
 * 창 영역이 사이드바 폴더를 받는다(#151, FR-LAY-13). 끄는 동안 점 아래 창의 놓을 곳을 {@link LayoutView} 가 보이고, 놓으면 그 경로 · 자리로
 * 연다. 탐색기에서 끈 파일은 점 아래 창에 경로로 넣는다(#384) — 탐색기에는 복사로 답해 원본을 옮기지 않게 한다. 그 밖의 것과 붙여넣기는 받지
 * 않는다. 창 영역을 벗어날 때 미리보기를 지우는 일은 {@link LayoutView} 가 놓기 대상에 단 리스너가 한다 —
 * {@link TransferHandler} 에는 벗어남 알림이 없다.
 */
final class FolderDrops extends TransferHandler {
    private final LayoutView view;

    FolderDrops(LayoutView view) {
        this.view = Objects.requireNonNull(view, "view");
    }

    @Override
    public boolean canImport(TransferSupport support) {
        if (!support.isDrop()) {
            return false;
        }
        Point at = support.getDropLocation().getDropPoint();
        DataFlavor[] flavors = support.getDataFlavors();
        boolean files = isFiles(flavors);
        int fileAction = fileDropAction(support.getSourceDropActions());
        if (files && fileAction == NONE) {
            view.endFolderHover();
            return false;
        }
        boolean accepted = hover(flavors, at.x, at.y);
        if (accepted && files) {
            support.setDropAction(fileAction);
        }
        return accepted;
    }

    @Override
    public boolean importData(TransferSupport support) {
        if (!support.isDrop()) {
            return false;
        }
        Point at = support.getDropLocation().getDropPoint();
        return drop(support.getTransferable(), at.x, at.y);
    }

    /** 끄는 중: 폴더 형식이나 탐색기 파일이고 점이 창 위면 받는다. 창 영역 좌표다. */
    boolean hover(DataFlavor[] flavors, int x, int y) {
        if (FolderTransfer.supports(flavors)) {
            return view.hoverFolder(x, y);
        }
        if (CopiedFiles.supports(flavors)) {
            return view.hoverFiles(x, y);
        }
        view.endFolderHover();
        return false;
    }

    /** 놓음: 폴더를 창 위에 놓았으면 열고, 탐색기 파일이면 그 창에 경로로 넣는다. */
    boolean drop(Transferable transferable, int x, int y) {
        Optional<WorkspacePath> path = FolderTransfer.read(transferable);
        if (path.isPresent()) {
            return view.dropFolder(path.get(), x, y);
        }
        List<Path> files = CopiedFiles.read(transferable);
        if (files.isEmpty()) {
            view.endFolderHover();
            return false;
        }
        return view.dropFiles(files, x, y);
    }

    /**
     * 탐색기 파일을 받을 동작(#384). 탐색기의 기본 동작은 같은 드라이브면 옮기기라 옮기기로 받으면 원본이 사라질 수 있다 — 끄는 쪽이 어떤 동작을
     * 골랐든 복사로만 받고, 끄는 쪽이 복사를 주지 않으면 받지 않는다({@link #NONE}).
     */
    static int fileDropAction(int sourceActions) {
        return (sourceActions & COPY) != 0 ? COPY : NONE;
    }

    // 폴더 형식이 먼저다(같은 앱 안에서 끈 것)
    private static boolean isFiles(DataFlavor[] flavors) {
        return !FolderTransfer.supports(flavors) && CopiedFiles.supports(flavors);
    }
}
