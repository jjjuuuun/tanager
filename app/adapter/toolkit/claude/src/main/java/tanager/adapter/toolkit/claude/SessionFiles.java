package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.out.ConversationProcess;
import tanager.domain.history.ConversationId;
import tools.jackson.core.JsonParser;

/**
 * Claude Code 가 실행 중인 프로세스마다 쓰는 {@code <사용자 폴더>/sessions/<pid>.json} 에서 대화와 프로세스를 읽는다(#322). 대화를 바꾸면({@code /clear}
 * · {@code /resume}) Claude Code 가 {@code sessionId} 를 고쳐 쓰므로 실행 명령보다 이 파일이 맞다.
 *
 * <p>이름이 {@code <숫자>.json} 인 파일만 연다 — 같은 폴더의 {@code .key} 등은 열지 않는다. {@code sessionId} · {@code pid} · {@code
 * procStart} 세 값만 문자열로 만들고 나머지는 건너뛴다. {@code procStart} 가 없는 기록은 프로세스를 확인할 수 없어 버린다. 공개된 형식이 아니라서 읽지 못하면
 * 조용히 없는 것으로 본다 — 초록 점이 없을 뿐이다. {@code startedAt}(밀리초 벽시계)은 있으면 함께 읽는다 — 이 프로세스 전에 남은 일을 가른다(#378).
 */
final class SessionFiles {
    private static final String FILE_NAME = "[0-9]{1,10}\\.json";
    // 실제 파일은 1KB 안팎이다
    private static final long MAX_BYTES = 64 * 1024;

    private final FileOpener opener;

    SessionFiles(FileOpener opener) {
        this.opener = Objects.requireNonNull(opener, "opener");
    }

    /** {@code sessions} 폴더의 기록. 폴더가 없거나 읽을 수 없으면 비어 있다. */
    List<ConversationProcess> read(Path sessions) {
        List<ConversationProcess> processes = new ArrayList<>();
        if (!Files.isDirectory(sessions)) {
            return processes;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(
                sessions, p -> p.getFileName().toString().matches(FILE_NAME))) {
            for (Path file : files) {
                one(file).ifPresent(processes::add);
            }
        } catch (IOException | DirectoryIteratorException e) {
            // 목록을 읽다 실패하면 그때까지 읽은 것만
        }
        return processes;
    }

    private Optional<ConversationProcess> one(Path file) {
        try (InputStream in = new BoundedInputStream(opener.open(file), MAX_BYTES)) {
            return StreamingJson.object(in, SessionFiles::process).value().flatMap(found -> found);
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private static Optional<ConversationProcess> process(JsonParser p) {
        Optional<ConversationId> id = Optional.empty();
        Optional<Long> pid = Optional.empty();
        Optional<String> started = Optional.empty();
        Optional<Instant> since = Optional.empty();
        for (String key = p.nextName(); key != null; key = p.nextName()) {
            p.nextToken();
            switch (key) {
                case "sessionId" -> id = StreamingJson.string(p).flatMap(ConversationId::parse);
                case "pid" ->
                    pid = StreamingJson.number(p)
                            .filter(text -> text.matches("[1-9][0-9]{0,9}"))
                            .map(Long::parseLong);
                case "procStart" -> started = StreamingJson.scalar(p).filter(text -> !text.isBlank());
                case "startedAt" ->
                    since = StreamingJson.number(p)
                            .filter(text -> text.matches("[1-9][0-9]{0,15}"))
                            .map(text -> Instant.ofEpochMilli(Long.parseLong(text)));
                default -> p.skipChildren();
            }
        }
        if (id.isEmpty() || pid.isEmpty() || started.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ConversationProcess(id.get(), pid.get(), started.get(), since));
    }
}
