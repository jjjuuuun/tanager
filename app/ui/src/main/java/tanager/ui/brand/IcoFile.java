package tanager.ui.brand;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Windows 아이콘 파일(.ico) 쓰기(#114). 256px 은 PNG 로 담고(Vista 이후 표준, 파일이 작다) 그보다 작으면 32비트 DIB(BGRA + AND
 * 마스크)로 담는다 — 작은 크기는 옛 셸 · 리소스 도구도 읽게.
 */
final class IcoFile {
    private static final int HEADER = 6;
    private static final int ENTRY = 16;
    private static final int BITMAP_INFO = 40;
    private static final int PNG_FROM = 256;

    private IcoFile() {}

    /** 그림 순서대로 담은 .ico 바이트. 그림은 정사각형 1 ~ 256px. */
    static byte[] encode(List<BufferedImage> images) {
        if (images.isEmpty()) {
            throw new IllegalArgumentException("그림이 없다");
        }
        List<byte[]> data = new ArrayList<>(images.size());
        for (BufferedImage image : images) {
            int size = image.getWidth();
            if (size != image.getHeight() || size < 1 || size > 256) {
                throw new IllegalArgumentException(
                        "아이콘은 1 ~ 256px 정사각형이다: " + image.getWidth() + "x" + image.getHeight());
            }
            data.add(size >= PNG_FROM ? png(image) : dib(image));
        }
        int total = HEADER + ENTRY * images.size();
        for (byte[] bytes : data) {
            total += bytes.length;
        }
        ByteBuffer out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        out.putShort((short) 0).putShort((short) 1).putShort((short) images.size());
        int offset = HEADER + ENTRY * images.size();
        for (int i = 0; i < images.size(); i++) {
            int size = images.get(i).getWidth();
            out.put((byte) (size % 256)).put((byte) (size % 256));
            out.put((byte) 0).put((byte) 0); // 팔레트 없음 · 예약
            out.putShort((short) 1).putShort((short) 32);
            out.putInt(data.get(i).length).putInt(offset);
            offset += data.get(i).length;
        }
        for (byte[] bytes : data) {
            out.put(bytes);
        }
        return out.array();
    }

    private static byte[] png(BufferedImage image) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            if (!ImageIO.write(image, "png", bytes)) {
                throw new IllegalStateException("PNG 쓰기 도구가 없다");
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // BITMAPINFOHEADER(높이는 그림 + 마스크라 두 배) → 아래 줄부터 BGRA → AND 마스크(32비트 알파가 있으면 0 이어도 된다, 줄마다 4바이트 맞춤)
    private static byte[] dib(BufferedImage image) {
        int size = image.getWidth();
        int maskRow = ((size + 31) / 32) * 4;
        ByteBuffer out = ByteBuffer.allocate(BITMAP_INFO + size * size * 4 + maskRow * size)
                .order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(BITMAP_INFO).putInt(size).putInt(size * 2);
        out.putShort((short) 1).putShort((short) 32);
        out.putInt(0).putInt(size * size * 4).putInt(0).putInt(0).putInt(0).putInt(0);
        for (int y = size - 1; y >= 0; y--) {
            for (int x = 0; x < size; x++) {
                out.putInt(image.getRGB(x, y));
            }
        }
        return out.array();
    }
}
