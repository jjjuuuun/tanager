package tanager.ui.files;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ChangedFile;

/**
 * AI 도구가 남긴 파일 화면(산출물 · Claude 데이터, #330)의 줄 하나.
 *
 * @param id 같은 줄을 알아보는 값 — 다시 읽어도 펼침 · 선택을 잇는다. 형제 안에서 하나다
 * @param label 왼쪽 글자
 * @param detail 오른쪽 흐린 글자(크기 · 시각)
 * @param tooltip 툴팁(경로 전체 등). 비면 없음
 * @param dim 흐리게 — 지금 없는 파일, 보관한 대화(#408)
 * @param target 열고 복사할 것. 묶음 머리면 empty
 * @param children 아래 줄
 * @param look 묶음 머리의 모양
 */
public record FileNode(
        String id,
        String label,
        String detail,
        String tooltip,
        boolean dim,
        Optional<Target> target,
        List<FileNode> children,
        Look look) {

    /** 묶음 머리의 모양. */
    public enum Look {
        /** 보통. */
        PLAIN,
        /** 맨 위가 아니어도 처음에 펼쳐 보인다. */
        OPEN,
        /** 도구함의 Local · Global 처럼 굵은 그룹 머리. */
        STRONG
    }

    /**
     * 줄이 가리키는 것.
     *
     * @param opens 열면 무엇이 열리는가
     * @param exists 지금 있는가 — 없으면 경로 복사만 된다
     * @param change 바뀐 내용을 볼 수 있으면 그 파일(#374). 비교할 이전 내용이 없다고 안 파일은 empty
     */
    public record Target(WorkspacePath path, Opens opens, boolean exists, Optional<ChangedFile> change) {
        public Target {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(opens, "opens");
            Objects.requireNonNull(change, "change");
        }

        /** 바뀐 내용이 없는 줄. */
        public Target(WorkspacePath path, Opens opens, boolean exists) {
            this(path, opens, exists, Optional.empty());
        }
    }

    /** 줄을 열면 열리는 것. */
    public enum Opens {
        /** 그 파일(실행될 수 있으면 담긴 폴더, {@link FileOpening}). */
        FILE,
        /** 그 폴더. */
        FOLDER,
        /** 그 파일이 담긴 폴더 — 내용을 열지 않을 파일. */
        CONTAINING_FOLDER
    }

    public FileNode {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(detail, "detail");
        Objects.requireNonNull(tooltip, "tooltip");
        Objects.requireNonNull(target, "target");
        children = List.copyOf(children);
        Objects.requireNonNull(look, "look");
    }

    /** 보통 줄. */
    FileNode(
            String id,
            String label,
            String detail,
            String tooltip,
            boolean dim,
            Optional<Target> target,
            List<FileNode> children) {
        this(id, label, detail, tooltip, dim, target, children, Look.PLAIN);
    }

    /** 묶음 머리. */
    static FileNode group(String id, String label, String detail, String tooltip, List<FileNode> children) {
        return new FileNode(id, label, detail, tooltip, false, Optional.empty(), children);
    }

    /** 모양만 바꾼 줄. */
    FileNode look(Look next) {
        return new FileNode(id, label, detail, tooltip, dim, target, children, next);
    }
}
