package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import tanager.domain.history.WorkspacePath;

/**
 * Claude Code 가 자동 메모리 폴더 이름({@code projects/<프로젝트>/memory})에 쓰는 프로젝트 뿌리(#379). 문서 memory "Storage location"
 * (2026-12-04 확인): "The {@code <project>} path is derived from the git repository, so all worktrees and subdirectories within
 * the same repo share one auto memory directory. Outside a git repo, the project root is used instead."
 *
 * <p>고른 폴더부터 위로 {@code .git}(폴더 또는 파일)이 있는 첫 폴더가 저장소다. {@code .git} 이 파일이면 그 {@code gitdir} 의 {@code
 * commondir} 로 본 저장소를 찾는다 — {@code gitdir} 이 {@code <공통 폴더>/worktrees/<이름>} 일 때만 worktree 로 보고(서브모듈 등은 그
 * 폴더 자신), 공통 폴더가 {@code .git} 이면 그 부모, 아니면(bare 저장소) 공통 폴더 자신이다. 저장소가 아니면 고른 폴더 자신이다.
 *
 * <p>{@code .git} 파일과 {@code commondir} 은 {@link Collector#peek} 로 읽는다 — 지문 재기도 같은 길을 걷는다.
 */
final class ProjectRoot {

    static final String GIT = ".git";
    static final String COMMON_DIR = "commondir";
    static final String WORKTREES = "worktrees";
    private static final String GITDIR_PREFIX = "gitdir:";
    /** {@code .git} 파일 · {@code commondir} 에서 읽는 최대 바이트 — 경로 한 줄이다. */
    static final int MAX_BYTES = 4096;

    private ProjectRoot() {}

    /** {@code layout} 의 고른 폴더가 속한 프로젝트 뿌리(그 환경의 경로). */
    static WorkspacePath of(ClaudeLayout layout, Collector out) {
        List<Location> candidates = new ArrayList<>();
        layout.base().ifPresent(candidates::add);
        candidates.addAll(layout.ancestors());
        for (Location dir : candidates) {
            Optional<Location> git = dir.child(GIT);
            if (git.isEmpty() || !out.exists(git.get().host())) {
                continue;
            }
            if (Files.isRegularFile(git.get().host())) {
                return mainWorktree(layout, dir, git.get(), out).orElse(dir.env());
            }
            return dir.env();
        }
        return layout.project();
    }

    // worktree 의 .git 파일 → 본 저장소 뿌리. worktree 모양이 아니면 empty(그 폴더 자신)
    private static Optional<WorkspacePath> mainWorktree(
            ClaudeLayout layout, Location dir, Location gitFile, Collector out) {
        Optional<WorkspacePath> gitDir = out.peek(gitFile, MAX_BYTES, ProjectRoot::firstLine)
                .flatMap(ProjectRoot::flatten)
                .filter(line -> line.startsWith(GITDIR_PREFIX))
                .map(line -> line.substring(GITDIR_PREFIX.length()).strip())
                .filter(raw -> !raw.isEmpty())
                .flatMap(raw -> resolve(dir.env(), raw));
        if (gitDir.isEmpty()) {
            return Optional.empty();
        }
        Optional<WorkspacePath> common = layout.locate(gitDir.get())
                .flatMap(location -> location.child(COMMON_DIR))
                .flatMap(file -> out.peek(file, MAX_BYTES, ProjectRoot::firstLine))
                .flatMap(ProjectRoot::flatten)
                .flatMap(raw -> resolve(gitDir.get(), raw));
        if (common.isEmpty() || !gitDir.get().parent().equals(resolve(common.get(), WORKTREES))) {
            return Optional.empty();
        }
        List<String> segments = common.get().segments();
        if (!segments.isEmpty() && segments.getLast().equals(GIT)) {
            return common.get().parent();
        }
        return common;
    }

    // 절대 경로면 그대로, 아니면 base 아래로(.. 은 WorkspacePath 가 푼다)
    private static Optional<WorkspacePath> resolve(WorkspacePath base, String raw) {
        Optional<WorkspacePath> absolute = WorkspacePath.of(base.env(), raw).value();
        if (absolute.isPresent()) {
            return absolute;
        }
        return WorkspacePath.of(base.env(), base.path() + "/" + raw).value();
    }

    private static Optional<String> flatten(String line) {
        String stripped = line.strip();
        return stripped.isEmpty() ? Optional.empty() : Optional.of(stripped);
    }

    private static String firstLine(InputStream in) throws IOException {
        String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        int end = text.indexOf('\n');
        return end < 0 ? text : text.substring(0, end);
    }
}
