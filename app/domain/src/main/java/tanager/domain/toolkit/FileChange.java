package tanager.domain.toolkit;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.toolkit.FileText.Format;

/**
 * 대화가 파일 하나에 한 변화(#374): 그 대화가 처음 손대기 전 내용과 지금 내용의 비교. 읽기 전용 값이다 — 내용은 화면에만 쓰고 저장 · 로그하지 않는다.
 */
public sealed interface FileChange {

    /** 비교할 이전 내용이 없다(되감기 스냅샷이 없거나 지워졌다). */
    record NoSnapshot() implements FileChange {}

    /** 한쪽이라도 이진 파일이다. */
    record Binary() implements FileChange {}

    /** 한쪽이라도 상한보다 크다. */
    record TooLarge() implements FileChange {}

    /**
     * 줄로 비교했다.
     *
     * @param created 이전에는 없던 파일(대화가 새로 만들었다)
     * @param gone 지금은 없는 파일
     * @param before 이전의 모양(줄바꿈 · 인코딩 · 마지막 줄바꿈). 없던 파일이면 {@link FileText.Format#EMPTY}
     * @param after 지금의 모양. 없는 파일이면 {@link FileText.Format#EMPTY}
     */
    record Compared(LineDiff diff, boolean created, boolean gone, Format before, Format after) implements FileChange {
        public Compared {
            Objects.requireNonNull(diff, "diff");
            Objects.requireNonNull(before, "before");
            Objects.requireNonNull(after, "after");
        }
    }

    /**
     * 두 판의 비교. empty 는 그때 파일이 없었다는 뜻이다. 이진이 큰 파일보다 먼저다 — 내용을 보일 수 없다는 것이 더 분명한 이유다.
     *
     * @param before 대화가 처음 손대기 전
     * @param after 지금
     */
    static FileChange between(Optional<byte[]> before, Optional<byte[]> after) {
        FileText old = before.map(FileText::decode).orElseGet(() -> new FileText.Text(List.of(), Format.EMPTY));
        FileText now = after.map(FileText::decode).orElseGet(() -> new FileText.Text(List.of(), Format.EMPTY));
        // sealed 전수 검사 — 이진이 큰 파일보다 먼저다
        return switch (old) {
            case FileText.Binary binary -> new Binary();
            case FileText.TooLarge large -> now instanceof FileText.Binary ? new Binary() : new TooLarge();
            case FileText.Text(List<String> oldLines, Format oldFormat) ->
                switch (now) {
                    case FileText.Binary binary -> new Binary();
                    case FileText.TooLarge large -> new TooLarge();
                    case FileText.Text(List<String> nowLines, Format nowFormat) ->
                        new Compared(
                                LineDiff.of(oldLines, nowLines),
                                before.isEmpty(),
                                after.isEmpty(),
                                oldFormat,
                                nowFormat);
                };
        };
    }

    /** 목록에 보일 요약. */
    default ChangeSummary summary() {
        return switch (this) {
            case NoSnapshot none -> ChangeSummary.of(ChangeSummary.Kind.NO_SNAPSHOT);
            case Binary binary -> ChangeSummary.of(ChangeSummary.Kind.BINARY);
            case TooLarge large -> ChangeSummary.of(ChangeSummary.Kind.TOO_LARGE);
            case Compared compared ->
                new ChangeSummary(
                        ChangeSummary.Kind.COUNTED,
                        compared.diff().added(),
                        compared.diff().removed(),
                        compared.diff().approximate());
        };
    }
}
