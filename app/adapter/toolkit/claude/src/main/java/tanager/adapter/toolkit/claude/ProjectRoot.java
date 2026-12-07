package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import tanager.domain.history.WorkspacePath;

/**
 * Claude Code 가 자동 메모리 폴더 이름({@code projects/<프로젝트>/memory})에 쓰는 프로젝트 뿌리(#379). 문서 memory "Storage location"
 * (2026-12-04 확인): "The {@code <project>} path is derived from the git repository, so all worktrees and subdirectories within
 * the same repo share one auto memory directory. Outside a git repo, the project root is used instead."
 *
 * <p>고른 폴더부터 위로 {@code .git}(폴더 또는 파일)이 있는 첫 폴더가 저장소다. {@code .git} 이 파일이면 git 의 worktree 연결을 따라 본
 * 저장소를 찾는다 — {@code gitdir} 이 {@code <공통 폴더>/worktrees/<이름>} 이고, 그 안의 {@code commondir} 이 공통 폴더를, {@code gitdir}
 * 파일이 거꾸로 이 {@code .git} 파일을 가리킬 때만. 그러면 공통 폴더가 {@code .git} 이면 그 부모, 아니면(bare 저장소) 공통 폴더 자신이다.
 * 연결이 맞지 않으면(서브모듈 등) 그 폴더 자신, 저장소가 아니면 고른 폴더 자신이다.
 *
 * <p>남이 만든 {@code .git} 파일이 다른 컴퓨터의 공유 폴더(UNC)를 가리키면 따라가지 않는다 — 폴더를 고르기만 해도 SMB 접속(NTLM 인증
 * 정보 노출)이 일어나지 않게. {@code \\wsl.localhost} · {@code \\wsl$} 와 {@code .git} 파일이 있는 폴더와 같은 공유 폴더만 예외다.
 *
 * <p>{@code .git} 폴더는 있는지만 지문에 적는다(git 작업마다 바뀌는 시각 때문에 다시 읽지 않게). {@code .git} 파일 · {@code commondir} ·
 * {@code gitdir} 은 {@link Collector#peek} 로 읽는다 — 지문 재기도 같은 길을 걷는다.
 */
final class ProjectRoot {

    static final String GIT = ".git";
    static final String COMMON_DIR = "commondir";
    static final String BACKLINK = "gitdir";
    static final String WORKTREES = "worktrees";
    private static final String GITDIR_PREFIX = "gitdir:";
    private static final String UNC = "\\\\";
    private static final List<String> LOCAL_SHARES = List.of("\\\\wsl.localhost\\", "\\\\wsl$\\");
    /** {@code .git} 파일 · {@code commondir} · {@code gitdir} 에서 읽는 최대 바이트 — 경로 한 줄이다. */
    static final int MAX_BYTES = 4096;

    private ProjectRoot() {}

    /** {@code layout} 의 고른 폴더가 속한 프로젝트 뿌리(그 환경의 경로). */
    static WorkspacePath of(ClaudeLayout layout, Collector out) {
        List<Location> candidates = new ArrayList<>();
        layout.base().ifPresent(candidates::add);
        candidates.addAll(layout.ancestors());
        for (Location dir : candidates) {
            Optional<Location> git = dir.child(GIT);
            if (git.isEmpty()) {
                continue;
            }
            switch (out.present(git.get().host())) {
                case MISSING -> {}
                case DIRECTORY -> {
                    return dir.env();
                }
                case FILE -> {
                    return mainWorktree(layout, dir, git.get(), out).orElse(dir.env());
                }
            }
        }
        return layout.project();
    }

    // worktree 의 .git 파일 → 본 저장소 뿌리. worktree 연결이 맞지 않으면 empty(그 폴더 자신)
    private static Optional<WorkspacePath> mainWorktree(
            ClaudeLayout layout, Location dir, Location gitFile, Collector out) {
        Optional<WorkspacePath> gitDir = line(out, gitFile)
                .filter(line -> line.startsWith(GITDIR_PREFIX))
                .map(line -> line.substring(GITDIR_PREFIX.length()).strip())
                .filter(raw -> !raw.isEmpty())
                .flatMap(raw -> resolve(dir.env(), raw))
                .filter(path -> reachable(dir.env(), path));
        if (gitDir.isEmpty()) {
            return Optional.empty();
        }
        Optional<Location> gitDirLocation = layout.locate(gitDir.get());
        Optional<WorkspacePath> common = gitDirLocation
                .flatMap(location -> location.child(COMMON_DIR))
                .flatMap(file -> line(out, file))
                .flatMap(raw -> resolve(gitDir.get(), raw))
                .filter(path -> reachable(dir.env(), path));
        if (common.isEmpty() || !gitDir.get().parent().equals(resolve(common.get(), WORKTREES))) {
            return Optional.empty();
        }
        // git 이 worktree 마다 적어 두는 거꾸로 가는 연결 — 남의 저장소를 가리키는 .git 파일을 걸러낸다
        Optional<WorkspacePath> backlink = gitDirLocation
                .flatMap(location -> location.child(BACKLINK))
                .flatMap(file -> line(out, file))
                .flatMap(raw -> resolve(gitDir.get(), raw));
        if (!backlink.equals(Optional.of(gitFile.env()))) {
            return Optional.empty();
        }
        Optional<WorkspacePath> parent = common.get().parent();
        // WorkspacePath 비교라 Windows 에서는 .GIT 도 같다
        boolean dotGit = parent.flatMap(p -> resolve(p, GIT)).equals(common);
        return dotGit ? parent : common;
    }

    // UNC 는 .git 파일이 있는 폴더와 같은 공유 폴더 · WSL 만 — 다른 컴퓨터로 나가지 않는다
    private static boolean reachable(WorkspacePath from, WorkspacePath to) {
        String path = to.path();
        if (!path.startsWith(UNC)) {
            return true;
        }
        String lower = path.toLowerCase(Locale.ROOT);
        if (LOCAL_SHARES.stream().anyMatch(lower::startsWith)) {
            return true;
        }
        return from.path().startsWith(UNC) && from.root().equalsIgnoreCase(to.root());
    }

    // 절대 경로면 그대로, 아니면 base 아래로(.. 은 WorkspacePath 가 푼다)
    private static Optional<WorkspacePath> resolve(WorkspacePath base, String raw) {
        Optional<WorkspacePath> absolute = WorkspacePath.of(base.env(), raw).value();
        if (absolute.isPresent()) {
            return absolute;
        }
        return WorkspacePath.of(base.env(), base.path() + "/" + raw).value();
    }

    private static Optional<String> line(Collector out, Location file) {
        return out.peek(file, MAX_BYTES, ProjectRoot::firstLine)
                .map(String::strip)
                .filter(text -> !text.isEmpty());
    }

    private static String firstLine(InputStream in) throws IOException {
        String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        int end = text.indexOf('\n');
        return end < 0 ? text : text.substring(0, end);
    }
}
