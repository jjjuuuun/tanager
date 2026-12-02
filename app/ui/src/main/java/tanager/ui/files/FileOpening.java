package tanager.ui.files;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tanager.domain.history.WorkspacePath;

/**
 * 줄을 열 때 무엇을 OS 에 넘길지(순수, #330). 폴더는 파일 탐색기로, 문서 · 이미지 · 소스는 OS 기본 프로그램으로 연다. 그 밖의 파일은 <b>담긴 폴더</b>를
 * 연다 — {@code .bat} · {@code .js} · {@code .py} 처럼 "열기"가 곧 실행인 파일이 있어, AI 가 만든 파일을 두 번 눌렀다고 실행하지 않는다.
 */
public final class FileOpening {
    private static final Set<String> DOCUMENTS = Set.of(
            "txt",
            "md",
            "json",
            "jsonc",
            "csv",
            "tsv",
            "log",
            "xml",
            "yaml",
            "yml",
            "toml",
            "ini",
            "properties",
            "html",
            "htm",
            "css",
            "svg",
            "png",
            "jpg",
            "jpeg",
            "gif",
            "webp",
            "bmp",
            "pdf",
            "docx",
            "xlsx",
            "pptx",
            "java",
            "kt",
            "sql",
            "gradle",
            "kts",
            "c",
            "h",
            "cpp",
            "hpp",
            "cs",
            "go",
            "rs",
            "tsx",
            "jsx");

    private FileOpening() {}

    /**
     * @param target OS 에 넘길 경로
     * @param folderInstead 파일 대신 담긴 폴더를 여는가(사용자에게 알린다)
     */
    public record Plan(Path target, boolean folderInstead) {
        public Plan {
            Objects.requireNonNull(target, "target");
        }
    }

    /** @param host 이 앱이 열 경로 */
    public static Plan plan(FileNode.Target target, Path host) {
        Path containing = Optional.ofNullable(host.getParent()).orElse(host);
        return switch (target.opens()) {
            case FOLDER -> new Plan(host, false);
            case CONTAINING_FOLDER -> new Plan(containing, false);
            case FILE -> document(target.path()) ? new Plan(host, false) : new Plan(containing, true);
        };
    }

    private static boolean document(WorkspacePath path) {
        String name = path.path().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        return dot >= 0 && DOCUMENTS.contains(name.substring(dot + 1));
    }
}
