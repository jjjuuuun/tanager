package tanager.platform.windows;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * 실행 파일(PE)의 파일 버전 정보를 파일을 실행하지 않고 읽는다(#328). {@code .rsrc} 섹션에서 고정 버전 정보({@code VS_FIXEDFILEINFO})를 찾는다.
 *
 * <p>{@code GetFileVersionInfo} 를 부르지 않는 이유: 이 모듈은 JNA 에 의존하지 않는다({@code WindowsAppearance} 와 같은 규칙). 읽는 값은 탐색기
 * 속성 창의 파일 버전과 같은 자리다.
 *
 * @param major 첫째 자리
 * @param minor 둘째 자리
 * @param build 셋째 자리
 * @param revision 넷째 자리
 */
record PeFileVersion(int major, int minor, int build, int revision) {
    private static final int DOS_HEADER = 64;
    private static final int PE_OFFSET_AT = 0x3c;
    private static final short DOS_MAGIC = 0x5a4d;
    private static final int PE_MAGIC = 0x00004550;
    // PE 시그니처(4) + COFF 헤더(20)
    private static final int COFF_HEADER = 24;
    private static final int SECTION_HEADER = 40;
    private static final int MAX_SECTIONS = 96;
    private static final String RESOURCES = ".rsrc\0\0\0";
    // 셸 실행 파일의 리소스는 수백 KB 다. 아이콘이 많은 파일을 골랐어도 메모리를 다 쓰지 않게 막는다
    private static final int MAX_RESOURCES = 16 * 1024 * 1024;
    private static final int FIXED_INFO_SIGNATURE = 0xfeef04bd;
    private static final int FIXED_INFO_STRUCT_VERSION = 0x00010000;
    private static final int FIXED_INFO_HEAD = 16;

    /** 버전을 읽지 못하면(PE 가 아님 · 버전 정보 없음 · 읽을 수 없음) 비어 있다. 블로킹, 예외를 던지지 않는다. */
    static Optional<PeFileVersion> read(String file) {
        try (SeekableByteChannel channel = Files.newByteChannel(Path.of(file))) {
            return resources(channel).flatMap(PeFileVersion::fixedInfo);
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private static Optional<ByteBuffer> resources(SeekableByteChannel channel) throws IOException {
        ByteBuffer dos = at(channel, 0, DOS_HEADER);
        if (dos.getShort(0) != DOS_MAGIC) {
            return Optional.empty();
        }
        long pe = Integer.toUnsignedLong(dos.getInt(PE_OFFSET_AT));
        ByteBuffer coff = at(channel, pe, COFF_HEADER);
        if (coff.getInt(0) != PE_MAGIC) {
            return Optional.empty();
        }
        int sections = Math.min(Short.toUnsignedInt(coff.getShort(6)), MAX_SECTIONS);
        long table = pe + COFF_HEADER + Short.toUnsignedInt(coff.getShort(20));
        for (int i = 0; i < sections; i++) {
            ByteBuffer section = at(channel, table + (long) i * SECTION_HEADER, SECTION_HEADER);
            if (isResources(section)) {
                int size = (int) Math.min(Integer.toUnsignedLong(section.getInt(16)), MAX_RESOURCES);
                return Optional.of(at(channel, Integer.toUnsignedLong(section.getInt(20)), size));
            }
        }
        return Optional.empty();
    }

    private static boolean isResources(ByteBuffer section) {
        for (int i = 0; i < RESOURCES.length(); i++) {
            if (section.get(i) != RESOURCES.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    // 고정 정보는 4바이트 경계에 있다. 버전을 적지 않은 파일은 0.0.0.0 이다 — 없는 것으로 본다
    private static Optional<PeFileVersion> fixedInfo(ByteBuffer resources) {
        for (int i = 0; i + FIXED_INFO_HEAD <= resources.limit(); i += Integer.BYTES) {
            if (resources.getInt(i) == FIXED_INFO_SIGNATURE && resources.getInt(i + 4) == FIXED_INFO_STRUCT_VERSION) {
                int high = resources.getInt(i + 8);
                int low = resources.getInt(i + 12);
                return high == 0 && low == 0
                        ? Optional.empty()
                        : Optional.of(new PeFileVersion(high >>> 16, high & 0xffff, low >>> 16, low & 0xffff));
            }
        }
        return Optional.empty();
    }

    private static ByteBuffer at(SeekableByteChannel channel, long position, int size) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        channel.position(position);
        while (buffer.hasRemaining()) {
            if (channel.read(buffer) < 0) {
                break;
            }
        }
        // 잘린 파일이면 남은 자리는 0 이다
        return buffer.rewind();
    }
}
