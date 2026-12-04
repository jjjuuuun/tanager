package tanager.application.service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.in.PasteFilesUseCase;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.PathTranslation;
import tanager.domain.session.ShellProfile;
import tanager.domain.session.ShellWords;

/**
 * 붙여넣기 · 끌어 놓기의 파일 경로(FR-SES-05, #384). 호스트 경로 → 작업 경로({@link HostFiles}) → 셸 환경({@link PathTranslation}) →
 * 셸 형식 · 감싸기({@link ShellWords}). 모두 순수 계산이라 상태가 없다.
 */
public final class FilePaste implements PasteFilesUseCase {
    private final HostFiles hosts;
    private final PathTranslation paths;

    public FilePaste(HostFiles hosts, PathTranslation paths) {
        this.hosts = Objects.requireNonNull(hosts, "hosts");
        this.paths = Objects.requireNonNull(paths, "paths");
    }

    @Override
    public Optional<String> text(List<Path> files, ShellProfile shell) {
        Objects.requireNonNull(shell, "shell");
        List<String> words = new ArrayList<>();
        for (Path file : List.copyOf(files)) {
            words.add(word(file, shell));
        }
        // 제어 문자가 든 파일은 join 이 뺀다(받은 경로 그대로 넣는 길도 같다) — 모두 빠지면 넣을 것이 없다
        String line = ShellWords.join(shell.kind(), words);
        return line.isEmpty() ? Optional.empty() : Optional.of(line);
    }

    // 셸 환경에 없는 경로(다른 배포판 · 네트워크 공유를 WSL 에)도 버리지 않는다 — 받은 경로가 보여야 사용자가 고칠 수 있다
    private String word(Path file, ShellProfile shell) {
        return hosts.workspacePath(file)
                .map(host -> paths.translate(host, shell.env())
                        .map(path -> ShellWords.pathText(shell.kind(), path))
                        .orElse(host.path()))
                .orElse(file.toString());
    }
}
