package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.out.ConversationProcess;
import tanager.domain.history.RunningTask;

/**
 * 실행 중인 대화 하나가 지금 돌리는 서브에이전트({@link SubagentFiles}) · 백그라운드 명령({@link BackgroundCommands})을 모은다(#378). 대화
 * 기록({@code <projects>/<아무 폴더>/<세션ID>.jsonl})을 한 번 찾으면 기억하고, 없으면 {@link #RETRY} 동안 다시 찾지 않는다 — {@code
 * \\wsl.localhost} 위에서는 폴더마다 왕복이다. 그 프로세스가 시작하기 전에 띄운 명령은 뺀다(Claude Code 가 끝날 때 함께 끝났다).
 *
 * <p>확인은 한 번에 하나라 잠금 하나로 지킨다. 파일을 쓰지 않는다.
 */
final class RunningTaskFiles {
    /** 대화 하나에서 돌려줄 가장 많은 일 — 화면은 앞의 몇 개와 나머지 수만 보인다. 넘치는 것은 수에서도 빠진다. */
    static final int MAX_TASKS = 200;

    /** 기록을 찾지 못한 대화(첫 메시지 전)를 다시 찾기까지. */
    static final Duration RETRY = Duration.ofSeconds(30);

    private static final String EXTENSION = ".jsonl";
    private static final int MAX_CONVERSATIONS = 64;

    private final FileOpener opener;
    private final InstantSource clock;
    private final SubagentFiles subagents;
    private final Map<String, Path> transcripts = lru();
    private final Map<String, Instant> notFound = lru();
    private final Map<Path, BackgroundCommands> commands = lru();

    RunningTaskFiles(FileOpener opener, InstantSource clock) {
        this.opener = Objects.requireNonNull(opener, "opener");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.subagents = new SubagentFiles(opener);
    }

    private static <K, V> Map<K, V> lru() {
        return new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > MAX_CONVERSATIONS;
            }
        };
    }

    /** {@code projects}(앱이 읽을 경로)에서 {@code process} 의 대화가 돌리는 일. 읽을 수 없으면 비어 있다. */
    synchronized List<RunningTask> read(Path projects, ConversationProcess process) {
        Optional<Path> transcript = transcript(projects, process.id().value());
        if (transcript.isEmpty()) {
            return List.of();
        }
        Path file = transcript.get();
        Optional<Instant> since = process.since();
        // 명령을 먼저 읽는다 — 그 기록의 알림 · 멈추기가 서브에이전트의 끝도 알려 준다
        BackgroundCommands known = commands.computeIfAbsent(file, f -> new BackgroundCommands());
        Optional<List<RunningTask>> reading = commands(file, known);
        if (reading.isEmpty()) {
            return List.of();
        }
        List<RunningTask> tasks = new ArrayList<>(subagents.read(
                file.resolveSibling(process.id().value()).resolve("subagents"), since, clock.instant(), known::ended));
        for (RunningTask command : reading.get()) {
            boolean earlier = since.isPresent()
                    && command.started().isPresent()
                    && command.started().get().isBefore(since.get());
            if (!earlier) {
                tasks.add(command);
            }
        }
        tasks.sort(RunningTask.ORDER);
        return List.copyOf(tasks.size() > MAX_TASKS ? tasks.subList(0, MAX_TASKS) : tasks);
    }

    private Optional<List<RunningTask>> commands(Path file, BackgroundCommands known) {
        try {
            return Optional.of(known.read(file, opener));
        } catch (IOException | RuntimeException e) {
            // 읽다 끊겼으면 다음에 처음부터 — 반쯤 읽은 상태를 믿지 않는다
            commands.remove(file);
            return Optional.empty();
        }
    }

    // ID 는 [A-Za-z0-9_-] 라 파일 이름으로 써도 폴더를 벗어나지 않는다
    private Optional<Path> transcript(Path projects, String id) {
        Path known = transcripts.get(id);
        if (known != null && known.startsWith(projects) && Files.isRegularFile(known)) {
            return Optional.of(known);
        }
        transcripts.remove(id);
        Instant now = clock.instant();
        Instant missed = notFound.get(id);
        if (missed != null && Duration.between(missed, now).compareTo(RETRY) < 0) {
            return Optional.empty();
        }
        Optional<Path> found = search(projects, id + EXTENSION);
        found.ifPresentOrElse(
                path -> {
                    transcripts.put(id, path);
                    notFound.remove(id);
                },
                () -> notFound.put(id, now));
        return found;
    }

    private static Optional<Path> search(Path projects, String name) {
        if (!Files.isDirectory(projects)) {
            return Optional.empty();
        }
        try (DirectoryStream<Path> folders = Files.newDirectoryStream(projects)) {
            for (Path folder : folders) {
                Path candidate = folder.resolve(name);
                if (Files.isRegularFile(candidate)) {
                    return Optional.of(candidate);
                }
            }
        } catch (IOException | DirectoryIteratorException e) {
            // 목록을 읽지 못하면 이번에는 없다
        }
        return Optional.empty();
    }
}
