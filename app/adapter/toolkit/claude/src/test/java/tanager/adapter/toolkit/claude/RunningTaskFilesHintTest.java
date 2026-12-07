package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.ConversationProcess;
import tanager.domain.history.ConversationId;

/** 실행 중인 대화의 기록 위치를 대화 목록에서 본 위치로 먼저 찾는다(#378). 파일은 모두 합성이다. */
class RunningTaskFilesHintTest {
    private static final Instant NOW = Instant.parse("2026-12-07T01:10:00Z");

    @TempDir
    Path root;

    private Path wslProjects;
    private Path winProjects;
    private final List<Path> listed = new ArrayList<>();
    private RunningTaskFiles files;

    @BeforeEach
    void folders() {
        wslProjects = root.resolve("wsl").resolve("projects");
        winProjects = root.resolve("win").resolve("projects");
        files = new RunningTaskFiles(Files::newInputStream, () -> NOW, new FolderEntries() {
            @Override
            public FileTime modified(Path folder) throws IOException {
                return FolderEntries.SYSTEM.modified(folder);
            }

            @Override
            public void list(Path folder, BiConsumer<Path, BasicFileAttributes> each) throws IOException {
                listed.add(folder);
                FolderEntries.SYSTEM.list(folder, each);
            }
        });
    }

    private static Path transcript(Path projects, String folder, String id) throws IOException {
        Path file = Files.createDirectories(projects.resolve(folder)).resolve(id + ".jsonl");
        Files.writeString(file, "");
        return file;
    }

    private static ConversationProcess process(String id) {
        return new ConversationProcess(new ConversationId(id), 7, "1", Optional.empty());
    }

    @Test
    @DisplayName("대화 목록에서 본 위치가 있으면 프로젝트 폴더를 뒤지지 않는다 — 없으면 뒤진다")
    void hintSkipsSearch() throws IOException {
        // given
        Path known = transcript(wslProjects, "-home-me-b", "c-1");
        transcript(wslProjects, "-home-me-a", "c-2");
        files.known(wslProjects, List.of(known));

        // when
        files.read(wslProjects, process("c-1"));
        List<Path> withHint = List.copyOf(listed);
        files.read(wslProjects, process("c-2"));

        // then
        assertThat(withHint).doesNotContain(wslProjects);
        assertThat(listed).contains(wslProjects);
    }

    @Test
    @DisplayName("한 환경을 다시 읽어도 다른 환경의 힌트는 남고, 그 환경에서 사라진 기록의 힌트는 빠진다")
    void hintsPerEnvironment() throws IOException {
        // given
        Path wsl = transcript(wslProjects, "-home-me-a", "c-w");
        Path win = transcript(winProjects, "C--Users-me-a", "c-x");
        Path wslNew = transcript(wslProjects, "-home-me-a", "c-n");
        files.known(wslProjects, List.of(wsl));
        files.known(winProjects, List.of(win));

        // when — WSL 을 다시 읽었더니 c-w 는 목록에 없다
        files.known(wslProjects, List.of(wslNew));
        files.read(winProjects, process("c-x"));
        List<Path> other = List.copyOf(listed);
        files.read(wslProjects, process("c-w"));

        // then
        assertThat(other).doesNotContain(winProjects);
        assertThat(listed).contains(wslProjects);
    }
}
