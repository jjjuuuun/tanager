package tanager.ui.terminal;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.File;
import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 탐색기에서 복사하거나 끈 파일 목록(#384). Windows 의 CF_HDROP 을 Java 는 {@link DataFlavor#javaFileListFlavor} 로 준다. */
public final class CopiedFiles {
    private static final System.Logger LOG = System.getLogger(CopiedFiles.class.getName());

    private CopiedFiles() {}

    /** {@code flavors} 에 파일 목록 형식이 있는가(끄는 중에는 값을 꺼내지 않고 형식만 본다). */
    public static boolean supports(DataFlavor[] flavors) {
        return Arrays.asList(flavors).contains(DataFlavor.javaFileListFlavor);
    }

    /** 넘어온 파일들의 경로(받은 순서). 파일 목록이 아니거나 꺼내지 못하면 비어 있다. 경로로 읽을 수 없는 이름은 건너뛴다. */
    public static List<Path> read(Transferable transferable) {
        if (!transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
            return List.of();
        }
        try {
            return transferable.getTransferData(DataFlavor.javaFileListFlavor) instanceof List<?> list
                    ? paths(list)
                    : List.of();
        } catch (UnsupportedFlavorException | IOException | IllegalStateException e) {
            // 다른 프로그램이 클립보드를 잡고 있으면 IllegalStateException — 이번에는 건너뛴다
            LOG.log(System.Logger.Level.DEBUG, "파일 목록을 읽지 못했다", e);
            return List.of();
        }
    }

    private static List<Path> paths(List<?> list) {
        List<Path> paths = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof File file) {
                try {
                    paths.add(file.toPath());
                } catch (InvalidPathException e) {
                    LOG.log(System.Logger.Level.DEBUG, "경로로 읽을 수 없는 파일 이름을 건너뛴다", e);
                }
            }
        }
        return List.copyOf(paths);
    }
}
