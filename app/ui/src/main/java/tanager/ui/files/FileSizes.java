package tanager.ui.files;

import java.util.Locale;
import tanager.domain.toolkit.StoredItem;
import tanager.ui.i18n.Msg;

/** 크기 글자(순수, #330). 1 KB = 1024 바이트 — 탐색기와 같은 값이다. */
final class FileSizes {
    private static final long KIB = 1024;
    private static final long MIB = KIB * 1024;
    private static final long GIB = MIB * 1024;

    private FileSizes() {}

    static String text(long bytes) {
        if (bytes >= GIB) {
            return Msg.FILES_SIZE_GB.text(number(bytes, GIB));
        }
        if (bytes >= MIB) {
            return Msg.FILES_SIZE_MB.text(number(bytes, MIB));
        }
        return Msg.FILES_SIZE_KB.text((bytes + KIB - 1) / KIB);
    }

    /** 끝까지 세지 못했으면 "이상". */
    static String text(StoredItem item) {
        String size = text(item.bytes());
        return item.partial() ? Msg.FILES_SIZE_PARTIAL.text(size) : size;
    }

    private static String number(long bytes, long unit) {
        return String.format(Locale.ROOT, "%.1f", (double) bytes / unit);
    }
}
