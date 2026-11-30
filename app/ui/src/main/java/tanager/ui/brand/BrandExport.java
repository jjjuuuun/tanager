package tanager.ui.brand;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * 빌드가 부르는 아이콘 생성기(#114, Gradle {@code appIcon}): 앱이 창 아이콘으로 쓰는 그림 그대로 {@code tanager.ico}(jpackage
 * {@code --icon}) 와 크기별 {@code tanager-<크기>.png} 를 만든다. 네트워크 · 외부 도구 없이 Java2D 만 쓴다.
 */
public final class BrandExport {
    private static final System.Logger LOG = System.getLogger(BrandExport.class.getName());

    /** 만드는 아이콘 파일 이름. */
    public static final String ICO = "tanager.ico";

    private BrandExport() {}

    /** {@code args[0]} = 출력 폴더(없으면 만든다). */
    public static void main(String[] args) throws IOException {
        if (args.length != 1) {
            throw new IllegalArgumentException("사용법: BrandExport <출력 폴더>");
        }
        write(Path.of(args[0]));
    }

    static void write(Path dir) throws IOException {
        Files.createDirectories(dir);
        List<BufferedImage> images = AppIcon.images();
        Files.write(dir.resolve(ICO), IcoFile.encode(images));
        for (BufferedImage image : images) {
            Path png = dir.resolve("tanager-" + image.getWidth() + ".png");
            if (!ImageIO.write(image, "png", png.toFile())) {
                throw new IOException("PNG 쓰기 도구가 없다: " + png);
            }
        }
        LOG.log(System.Logger.Level.INFO, "아이콘 " + images.size() + "개 → " + dir.toAbsolutePath());
    }
}
