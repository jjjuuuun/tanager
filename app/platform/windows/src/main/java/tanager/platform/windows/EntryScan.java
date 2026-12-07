package tanager.platform.windows;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.ReadableByteChannel;
import java.nio.charset.StandardCharsets;

/**
 * NUL 로 나뉜 항목들({@code /proc/<pid>/environ})에 어떤 표시로 시작하는 항목이 있는지만 바이트로 찾는다(#322). 환경 변수에는 API 키 같은 비밀값이 있을
 * 수 있어 내용을 문자열로 만들거나 돌려주지 않고, 본 버퍼는 0 으로 지운다.
 */
final class EntryScan {
    private EntryScan() {}

    /**
     * {@code prefix} 가 맨 앞이나 NUL 바로 뒤에 있는가. {@code limit} 바이트까지만 읽고, 그 안에 없으면 false. {@code buffer} 는 어떻게 끝나든
     * 0 으로 지운다.
     */
    static boolean hasEntry(ReadableByteChannel in, String prefix, ByteBuffer buffer, long limit) throws IOException {
        return find(in, prefix, false, buffer, limit);
    }

    /**
     * 항목 하나가 정확히 {@code entry} 인가(#386 — {@code TANAGER_PANE=<값>} 처럼 값까지 같아야 할 때. {@code p3} 가 {@code p30} 에 맞지 않게).
     * 그 밖은 {@link #hasEntry} 와 같다.
     */
    static boolean hasWholeEntry(ReadableByteChannel in, String entry, ByteBuffer buffer, long limit)
            throws IOException {
        return find(in, entry, true, buffer, limit);
    }

    // whole 이면 맞은 뒤 바로 NUL 이나 파일 끝이어야 한다
    private static boolean find(ReadableByteChannel in, String prefix, boolean whole, ByteBuffer buffer, long limit)
            throws IOException {
        byte[] wanted = prefix.getBytes(StandardCharsets.US_ASCII);
        // 지금 항목에서 맞은 바이트 수. 어긋났으면 다음 NUL 까지 -1
        int matched = 0;
        long left = limit;
        try {
            while (left > 0) {
                buffer.clear().limit((int) Math.min(buffer.capacity(), left));
                int read = in.read(buffer);
                if (read < 0) {
                    return whole && matched == wanted.length;
                }
                left -= read;
                buffer.flip();
                while (buffer.hasRemaining()) {
                    byte b = buffer.get();
                    if (b == 0) {
                        if (whole && matched == wanted.length) {
                            return true;
                        }
                        matched = 0;
                    } else if (matched == wanted.length) {
                        // whole 인데 값이 더 길다
                        matched = -1;
                    } else if (matched >= 0) {
                        matched = b == wanted[matched] ? matched + 1 : -1;
                        if (matched == wanted.length && !whole) {
                            return true;
                        }
                    }
                }
            }
            return false;
        } finally {
            wipe(buffer);
        }
    }

    private static void wipe(ByteBuffer buffer) {
        buffer.clear();
        while (buffer.hasRemaining()) {
            buffer.put((byte) 0);
        }
    }
}
