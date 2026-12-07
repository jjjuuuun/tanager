package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tanager.domain.history.PastConversation;
import tanager.domain.history.RunningTask;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;

/**
 * 대화의 서브에이전트 폴더({@code <projects>/<폴더>/<세션ID>/subagents/})에서 지금 도는 서브에이전트를 찾는다(#378). 기록 파일 {@code
 * agent-<id>.jsonl} 은 공식 문서에 있고, 옆의 {@code agent-<id>.meta.json} 은 공개 사양이 아니라 Claude Code 2.1.3xx 가 쓰는 모양을 본
 * 규칙이다: 서브에이전트가 끝나면 {@code "finished": true} 가 붙는다.
 *
 * <p>실행 중 = 메타에 끝 표시가 없고, 그 프로세스가 시작한 뒤에 기록이 쓰였고({@code since} — 비정상 종료한 전 실행이 남긴 것을 뺀다), 마지막 기록이
 * {@link #IDLE_LIMIT} 안이다(끝 표시 없이 멈춘 것을 언젠가는 지운다). 메타에서는 종류 · 설명 · 끝 표시만, 기록에서는 첫 줄의 {@code timestamp} 만
 * 읽는다 — 지시문(첫 줄의 message)은 문자열로 만들지 않고 건너뛴다. 메타는 (크기, 수정 시각)이 같으면, 시작 시각은 한 번 읽으면 다시 열지 않는다.
 *
 * <p>스레드 안전하지 않다 — 부르는 쪽({@link RunningTaskFiles})이 잠근다.
 */
final class SubagentFiles {
    /** 이만큼 기록을 쓰지 않은 서브에이전트는 끝 표시가 없어도 멈춘 것으로 본다. 긴 셸 명령(최대 10분)을 기다리는 것보다 넉넉하다. */
    static final Duration IDLE_LIMIT = Duration.ofHours(1);

    private static final Pattern META =
            Pattern.compile("agent-([A-Za-z0-9_-]{1," + RunningTask.MAX_ID + "})\\.meta\\.json");
    // 실제 메타는 400바이트 안팎이다
    private static final long MAX_META_BYTES = 64 * 1024;
    // 첫 줄은 지시문을 담는다 — 이보다 길면 시작 시각 없이 보인다
    private static final long MAX_FIRST_LINE = 1024 * 1024;
    private static final int MAX_ENTRIES = 1024;

    private record Meta(
            long size, FileTime modified, boolean finished, Optional<String> type, Optional<String> about) {}

    // 첫 줄에서 시작 시각을 찾지 못했으면 그때 크기를 적어 둔다 — 크기가 바뀌면 다시 본다
    private record Start(long size, Optional<Instant> at) {}

    private final FileOpener opener;
    private final Map<Path, Meta> metas = lru();
    private final Map<Path, Start> starts = lru();

    SubagentFiles(FileOpener opener) {
        this.opener = Objects.requireNonNull(opener, "opener");
    }

    private static <V> Map<Path, V> lru() {
        return new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Path, V> eldest) {
                return size() > MAX_ENTRIES;
            }
        };
    }

    /** {@code folder}(서브에이전트 폴더)에서 지금 도는 것. 폴더가 없거나 읽을 수 없으면 비어 있다. */
    List<RunningTask> read(Path folder, Optional<Instant> since, Instant now) {
        List<RunningTask> running = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return running;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(
                folder, p -> META.matcher(p.getFileName().toString()).matches())) {
            for (Path file : files) {
                one(folder, file, since, now).ifPresent(running::add);
            }
        } catch (IOException | DirectoryIteratorException e) {
            // 목록을 읽다 실패하면 그때까지 찾은 것만
        }
        return running;
    }

    private Optional<RunningTask> one(Path folder, Path metaFile, Optional<Instant> since, Instant now) {
        Matcher name = META.matcher(metaFile.getFileName().toString());
        if (!name.matches()) {
            return Optional.empty();
        }
        String id = name.group(1);
        try {
            BasicFileAttributes attributes = Files.readAttributes(metaFile, BasicFileAttributes.class);
            Optional<Meta> meta = meta(metaFile, attributes);
            if (meta.isEmpty() || meta.get().finished()) {
                return Optional.empty();
            }
            Path log = folder.resolve("agent-" + id + ".jsonl");
            Optional<BasicFileAttributes> logAttributes = attributes(log);
            Instant lastWrite = latest(attributes.lastModifiedTime(), logAttributes);
            if ((since.isPresent() && lastWrite.isBefore(since.get()))
                    || Duration.between(lastWrite, now).compareTo(IDLE_LIMIT) > 0) {
                return Optional.empty();
            }
            Optional<Instant> started = logAttributes.flatMap(a -> start(log, a.size()));
            Optional<String> type = meta.get().type().flatMap(SubagentFiles::shown);
            Optional<String> label =
                    meta.get().about().flatMap(SubagentFiles::shown).or(() -> type);
            return Optional.of(new RunningTask(RunningTask.Kind.SUBAGENT, id, label.orElse(id), type, started));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    // 비밀값을 가리고 한 줄로
    static Optional<String> shown(String raw) {
        return PastConversation.summarize(SecretMask.commandLine(raw, List.of()));
    }

    private static Optional<BasicFileAttributes> attributes(Path file) throws IOException {
        try {
            return Optional.of(Files.readAttributes(file, BasicFileAttributes.class));
        } catch (NoSuchFileException e) {
            return Optional.empty();
        }
    }

    private static Instant latest(FileTime meta, Optional<BasicFileAttributes> log) {
        Instant at = meta.toInstant();
        if (log.isPresent() && log.get().lastModifiedTime().toInstant().isAfter(at)) {
            return log.get().lastModifiedTime().toInstant();
        }
        return at;
    }

    private Optional<Meta> meta(Path file, BasicFileAttributes attributes) throws IOException {
        Meta known = metas.get(file);
        if (known != null
                && known.size() == attributes.size()
                && known.modified().equals(attributes.lastModifiedTime())) {
            return Optional.of(known);
        }
        try (InputStream in = new BoundedInputStream(opener.open(file), MAX_META_BYTES)) {
            Optional<Meta> read = StreamingJson.object(
                            in, p -> metaBody(p, attributes.size(), attributes.lastModifiedTime()))
                    .value();
            read.ifPresentOrElse(meta -> metas.put(file, meta), () -> metas.remove(file));
            return read;
        }
    }

    private static Meta metaBody(JsonParser p, long size, FileTime modified) {
        boolean finished = false;
        Optional<String> type = Optional.empty();
        Optional<String> about = Optional.empty();
        for (String key = p.nextName(); key != null; key = p.nextName()) {
            p.nextToken();
            switch (key) {
                case "finished" -> finished = p.currentToken() == JsonToken.VALUE_TRUE;
                case "agentType" -> type = StreamingJson.string(p);
                case "description" -> about = StreamingJson.string(p);
                default -> p.skipChildren();
            }
        }
        return new Meta(size, modified, finished, type, about);
    }

    private Optional<Instant> start(Path log, long size) {
        Start known = starts.get(log);
        if (known != null && (known.at().isPresent() || known.size() == size)) {
            return known.at();
        }
        Optional<Instant> at;
        try (InputStream in = new BoundedInputStream(opener.open(log), MAX_FIRST_LINE)) {
            at = StreamingJson.object(in, SubagentFiles::timestamp).value().flatMap(found -> found);
        } catch (IOException e) {
            at = Optional.empty();
        }
        starts.put(log, new Start(size, at));
        return at;
    }

    private static Optional<Instant> timestamp(JsonParser p) {
        Optional<Instant> at = Optional.empty();
        for (String key = p.nextName(); key != null; key = p.nextName()) {
            p.nextToken();
            if (key.equals("timestamp")) {
                at = StreamingJson.string(p).flatMap(SubagentFiles::instant);
            } else {
                p.skipChildren();
            }
        }
        return at;
    }

    static Optional<Instant> instant(String text) {
        try {
            return Optional.of(Instant.parse(text));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }
}
