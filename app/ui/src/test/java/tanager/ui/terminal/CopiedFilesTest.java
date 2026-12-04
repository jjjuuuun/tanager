package tanager.ui.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.File;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 탐색기가 준 파일 목록 읽기(#384). */
class CopiedFilesTest {

    private record Files(List<?> items) implements Transferable {
        @Override
        public DataFlavor[] getTransferDataFlavors() {
            return new DataFlavor[] {DataFlavor.javaFileListFlavor};
        }

        @Override
        public boolean isDataFlavorSupported(DataFlavor flavor) {
            return DataFlavor.javaFileListFlavor.equals(flavor);
        }

        @Override
        public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
            if (!isDataFlavorSupported(flavor)) {
                throw new UnsupportedFlavorException(flavor);
            }
            return items;
        }
    }

    @Test
    @DisplayName("경로로 읽을 수 없는 이름(NUL)과 파일이 아닌 항목은 건너뛰고 나머지를 받은 순서대로")
    void skipsUnreadableNames() {
        // given
        Files files = new Files(
                List.of(new File("C:\\a.txt"), new File("bad\u0000name"), "not a file", new File("C:\\b.txt")));

        // when
        List<Path> paths = CopiedFiles.read(files);

        // then
        assertThat(paths).containsExactly(Path.of("C:\\a.txt"), Path.of("C:\\b.txt"));
    }

    @Test
    @DisplayName("파일 목록 형식이 아니면 비어 있고, 형식만으로 받을지 판단한다")
    void otherFlavorsAreNothing() {
        // given
        StringSelection text = new StringSelection("C:\\a.txt");

        // when · then
        assertThat(CopiedFiles.read(text)).isEmpty();
        assertThat(CopiedFiles.supports(text.getTransferDataFlavors())).isFalse();
        assertThat(CopiedFiles.supports(new Files(List.of()).getTransferDataFlavors()))
                .isTrue();
    }
}
