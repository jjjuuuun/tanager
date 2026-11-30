package tanager.ui.brand;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Windows 아이콘 파일(.ico) 쓰기(#114): 256 은 PNG, 그보다 작으면 32비트 DIB(옛 셸 호환). */
class IcoFileTest {
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private static BufferedImage filled(int size, int argb) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                image.setRGB(x, y, argb);
            }
        }
        return image;
    }

    @Test
    @DisplayName("머리 · 목차 · 그림 자리가 맞다")
    void encode_headerAndDirectory() {
        // given
        List<BufferedImage> images = List.of(filled(16, 0xFF112233), filled(48, 0x80445566), filled(256, 0xFF778899));

        // when
        ByteBuffer ico = ByteBuffer.wrap(IcoFile.encode(images)).order(ByteOrder.LITTLE_ENDIAN);

        // then — ICONDIR
        assertThat(ico.getShort(0)).isZero();
        assertThat(ico.getShort(2)).isEqualTo((short) 1);
        assertThat(ico.getShort(4)).isEqualTo((short) 3);
        int expectedOffset = 6 + 16 * 3;
        int[] sizes = {16, 48, 256};
        for (int i = 0; i < 3; i++) {
            int entry = 6 + 16 * i;
            // 256 은 0 으로 적는다
            assertThat(Byte.toUnsignedInt(ico.get(entry))).isEqualTo(sizes[i] % 256);
            assertThat(Byte.toUnsignedInt(ico.get(entry + 1))).isEqualTo(sizes[i] % 256);
            assertThat(ico.getShort(entry + 4)).as("planes").isEqualTo((short) 1);
            assertThat(ico.getShort(entry + 6)).as("bpp").isEqualTo((short) 32);
            int length = ico.getInt(entry + 8);
            int offset = ico.getInt(entry + 12);
            assertThat(offset).as("그림 %d 자리", i).isEqualTo(expectedOffset);
            expectedOffset += length;
        }
        assertThat(expectedOffset).as("파일 끝").isEqualTo(ico.capacity());
    }

    @Test
    @DisplayName("256 은 PNG, 작은 크기는 높이를 두 배로 적은 BITMAPINFOHEADER 다")
    void encode_pngForLargeDibForSmall() {
        // given
        byte[] bytes = IcoFile.encode(List.of(filled(32, 0xFF112233), filled(256, 0xFF778899)));
        ByteBuffer ico = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int dib = ico.getInt(6 + 12);
        int png = ico.getInt(6 + 16 + 12);

        // then
        assertThat(ico.getInt(dib)).as("biSize").isEqualTo(40);
        assertThat(ico.getInt(dib + 4)).as("biWidth").isEqualTo(32);
        assertThat(ico.getInt(dib + 8)).as("biHeight = XOR + AND").isEqualTo(64);
        assertThat(ico.getShort(dib + 14)).as("biBitCount").isEqualTo((short) 32);
        // 32 x 32 BGRA + AND 마스크(줄마다 4바이트)
        assertThat(ico.getInt(6 + 8)).isEqualTo(40 + 32 * 32 * 4 + 32 * 4);
        byte[] head = new byte[8];
        ico.get(png, head);
        assertThat(head).isEqualTo(PNG_SIGNATURE);
    }

    @Test
    @DisplayName("DIB 는 아래 줄부터 BGRA 로 담고 반투명 알파를 그대로 둔다")
    void encode_dibBottomUpBgra() {
        // given — 맨 윗줄 왼쪽만 다른 색
        BufferedImage image = filled(16, 0x80445566);
        image.setRGB(0, 0, 0xFF112233);

        // when
        ByteBuffer ico = ByteBuffer.wrap(IcoFile.encode(List.of(image))).order(ByteOrder.LITTLE_ENDIAN);
        int pixels = ico.getInt(6 + 12) + 40;

        // then — 첫 화소는 맨 아랫줄 왼쪽
        assertThat(ico.getInt(pixels)).isEqualTo(0x80445566);
        assertThat(ico.getInt(pixels + 15 * 16 * 4)).isEqualTo(0xFF112233);
    }

    @Test
    @DisplayName("빈 목록 · 정사각형이 아니거나 256 을 넘는 그림은 거절한다")
    void encode_invalid_rejected() {
        assertThatIllegalArgumentException().isThrownBy(() -> IcoFile.encode(List.of()));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> IcoFile.encode(List.of(new BufferedImage(16, 8, BufferedImage.TYPE_INT_ARGB))));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> IcoFile.encode(List.of(new BufferedImage(512, 512, BufferedImage.TYPE_INT_ARGB))));
    }
}
