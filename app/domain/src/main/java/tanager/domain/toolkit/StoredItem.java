package tanager.domain.toolkit;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.WorkspacePath;

/**
 * AI 도구가 남긴 파일 · 폴더 하나의 크기(FR-TK-12 · FR-TK-13, #330). 내용은 담지 않는다. 불변식: bytes ≥ 0, files ≥ 0.
 *
 * @param path 그 환경의 경로
 * @param bytes 크기 — 폴더면 안의 파일을 모두 더한 값
 * @param files 파일 수
 * @param partial 상한에 닿아 끝까지 세지 못했는가(실제 크기는 더 크다)
 * @param modified 가장 최근 수정 시각. 모르면 empty
 */
public record StoredItem(WorkspacePath path, long bytes, int files, boolean partial, Optional<Instant> modified) {
    public StoredItem {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(modified, "modified");
        if (bytes < 0 || files < 0) {
            throw new IllegalArgumentException("크기 · 파일 수는 음수일 수 없다: " + bytes + ", " + files);
        }
    }
}
