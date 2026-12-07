package tanager.adapter.toolkit.claude;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tanager.domain.history.RunningTask;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.json.JsonMapper;

/**
 * 대화 기록(JSONL) 하나에서 지금 백그라운드로 도는 셸 명령을 따라간다(#378). 공개 사양이 아니라 Claude Code 2.1.3xx 가 쓰는 모양을 본 규칙이다:
 *
 * <ul>
 *   <li>시작: {@code Bash} 도구 호출({@code tool_use}, 설명 · 명령)의 결과 줄에 {@code toolUseResult.backgroundTaskId} 가 오면 그 작업이 돈다
 *       ({@code run_in_background} 로 띄웠거나 시간이 다 돼 · Ctrl+B 로 넘어간 것 모두).
 *   <li>끝: 대기열 줄({@code queue-operation}), 사용자 줄, 첨부 줄({@code attachment} — 대화가 도는 중에 온 알림은 이것으로만 남는다. 출처
 *       {@code commandMode} · {@code origin.kind} 가 {@code task-notification} 이고 {@code attachment.prompt} 에 알림이 있다)의 글자가 {@code <task-notification>} 으로 시작하고 그 안에 {@code <task-id>} 와
 *       {@code <status>}(completed · failed · killed · stopped)가 있으면 끝났다. 도구 결과 안에 인용된 같은 글자는 보지 않는다. {@code
 *       TaskStop}(옛 이름 {@code KillShell}) 호출이 오류 없이 끝나도 그 작업은 끝났다 — 이때는 알림이 오지 않는다.
 *   <li>알림 · 멈추기는 서브에이전트 ID 에도 온다 — {@link #ended} 로 {@link SubagentFiles} 의 판정을 거든다.
 * </ul>
 *
 * <p>기록은 뒤에 덧붙기만 하므로 지난 자리에서 이어 읽고, (크기, 수정 시각)이 같으면 열지 않는다. 처음 볼 때는 끝 {@link #INITIAL_WINDOW} 만 읽는다 —
 * 그보다 앞에서 띄워 아직 도는 명령은 놓친다(기록이 수백 MB 일 수 있다). 찾는 글자가 없는 줄은 풀지 않고, 명령 · 설명 말고는 문자열로 만들지 않는다.
 * 이름은 비밀값을 가리고 한 줄로 줄여 담는다 — 원문 명령은 들고 있지 않는다.
 *
 * <p>스레드 안전하지 않다 — 부르는 쪽({@link RunningTaskFiles})이 잠근다.
 */
final class BackgroundCommands {
    /** 처음 볼 때 끝에서 읽는 바이트. */
    static final long INITIAL_WINDOW = 4L * 1024 * 1024;

    /** 이보다 긴 줄은 버린다 — Bash 호출 · 결과 · 알림 줄은 이보다 훨씬 짧다. */
    static final int MAX_LINE = 4 * 1024 * 1024;

    private static final int CHUNK = 128 * 1024;
    // 최근 Bash 호출(배경으로 넘어간 결과가 오면 꺼낸다 — 나머지는 오래된 것부터 밀려난다) · 도는 명령 · 끝난 작업 ID 를
    // 이만큼까지만 기억한다
    private static final int MAX_PENDING = 256;
    private static final int MAX_RUNNING = 256;
    private static final int MAX_DONE = 1024;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final byte[] TOOL_USE = ascii("\"tool_use\"");
    private static final byte[] BASH = ascii("\"Bash\"");
    private static final byte[] BACKGROUND_ID = ascii("\"backgroundTaskId\"");
    private static final String TASK_NOTIFICATION = "task-notification";
    private static final byte[] NOTIFICATION = ascii("<task-notification>");
    private static final byte[] TASK_STOP = ascii("\"TaskStop\"");
    private static final byte[] KILL_SHELL = ascii("\"KillShell\"");
    private static final byte[] TOOL_RESULT = ascii("\"tool_result\"");
    private static final String NOTIFICATION_START = "<task-notification>";
    private static final Pattern NOTICE =
            Pattern.compile("<task-notification>(.*?)</task-notification>", Pattern.DOTALL);
    private static final Pattern TASK_ID =
            Pattern.compile("<task-id>([A-Za-z0-9_-]{1," + RunningTask.MAX_ID + "})</task-id>");
    // 끝을 뜻하는 상태만 — 진행 상태 같은 알림이 생겨도 끝으로 보지 않는다
    private static final Pattern STATUS = Pattern.compile("<status>(?:completed|failed|killed|stopped)</status>");

    /** 결과를 기다리는 Bash 호출 — 보일 이름(가린 것)과 호출 시각. */
    private record Call(String label, Optional<Instant> at) {}

    /** 도는 명령. */
    private record Command(String label, Optional<Instant> started) {}

    private long offset = -1;
    private long size = -1;
    private Optional<FileTime> modified = Optional.empty();
    private final Map<String, Call> pending = bounded(MAX_PENDING);
    private final Map<String, Command> running = bounded(MAX_RUNNING);
    private final Map<String, Boolean> done = bounded(MAX_DONE);
    // 결과를 기다리는 멈추기 호출(호출 ID → 작업 ID)
    private final Map<String, String> stopping = bounded(MAX_PENDING);

    private static <V> Map<String, V> bounded(int max) {
        return new LinkedHashMap<>(16, 0.75f, false) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > max;
            }
        };
    }

    /** {@code file} 의 지금 도는 명령(시작 순). 바뀐 부분만 읽는다. */
    List<RunningTask> read(Path file, FileOpener opener) throws IOException {
        BasicFileAttributes now = Files.readAttributes(file, BasicFileAttributes.class);
        boolean same = now.size() == size && modified.equals(Optional.of(now.lastModifiedTime()));
        if (!same) {
            if (now.size() < offset) {
                // 줄었으면 다른 파일이다 — 처음부터
                reset();
            }
            follow(file, opener, now.size());
            size = now.size();
            modified = Optional.of(now.lastModifiedTime());
        }
        List<RunningTask> tasks = new ArrayList<>();
        for (Map.Entry<String, Command> entry : running.entrySet()) {
            Command command = entry.getValue();
            tasks.add(new RunningTask(
                    RunningTask.Kind.COMMAND, entry.getKey(), command.label(), Optional.empty(), command.started()));
        }
        return tasks;
    }

    private void reset() {
        offset = -1;
        pending.clear();
        running.clear();
        done.clear();
        stopping.clear();
    }

    private void follow(Path file, FileOpener opener, long length) throws IOException {
        long start = offset >= 0 ? offset : Math.max(0, length - INITIAL_WINDOW);
        try (InputStream in = opener.open(file)) {
            boolean cut = false;
            if (offset < 0 && start > 0) {
                // 창 바로 앞 1바이트로 창이 줄 시작에 맞는지 본다
                in.skipNBytes(start - 1);
                cut = in.read() != '\n';
            } else {
                in.skipNBytes(start);
            }
            offset = lines(in, start, cut);
        }
    }

    // 줄바꿈으로 끝난 줄만 읽고, 다음에 읽을 자리(마지막 줄바꿈 뒤)를 돌려준다. cut 이면 첫 줄(잘린 조각)은 버린다
    private long lines(InputStream in, long start, boolean cut) throws IOException {
        byte[] line = new byte[CHUNK];
        byte[] chunk = new byte[CHUNK];
        int length = 0;
        boolean skip = cut;
        long position = start;
        long next = start;
        for (int n = in.read(chunk); n >= 0; n = in.read(chunk)) {
            int from = 0;
            for (int i = 0; i < n; i++) {
                if (chunk[i] != '\n') {
                    continue;
                }
                if (!skip && length + i - from <= MAX_LINE) {
                    line = append(line, length, chunk, from, i - from);
                    line(line, length + i - from);
                }
                from = i + 1;
                next = position + from;
                length = 0;
                skip = false;
            }
            skip |= length + n - from > MAX_LINE;
            if (!skip) {
                line = append(line, length, chunk, from, n - from);
                length += n - from;
            }
            position += n;
        }
        return next;
    }

    private static byte[] append(byte[] line, int length, byte[] chunk, int from, int count) {
        byte[] room = line.length >= length + count
                ? line
                : Arrays.copyOf(line, Math.min(MAX_LINE, Math.max(length + count, line.length * 2)));
        System.arraycopy(chunk, from, room, length, count);
        return room;
    }

    /** 마지막으로 읽은 때 기록의 수정 시각. 읽기 전이면 비어 있다. */
    Optional<Instant> modified() {
        return modified.map(FileTime::toInstant);
    }

    /** 알림 · 멈추기로 끝났다고 본 작업 · 서브에이전트 ID 인가(마지막으로 읽은 데까지). */
    boolean ended(String id) {
        return done.containsKey(id);
    }

    private void line(byte[] line, int length) {
        boolean call = contains(line, length, TOOL_USE)
                && (contains(line, length, BASH)
                        || contains(line, length, TASK_STOP)
                        || contains(line, length, KILL_SHELL));
        boolean stopped = !stopping.isEmpty() && contains(line, length, TOOL_RESULT);
        boolean launched = contains(line, length, BACKGROUND_ID);
        boolean notice = contains(line, length, NOTIFICATION);
        if (!call && !launched && !notice && !stopped) {
            return;
        }
        try (JsonParser p = JSON.createParser(new ByteArrayInputStream(line, 0, length))) {
            if (p.nextToken() == JsonToken.START_OBJECT) {
                object(p);
            }
        } catch (JacksonException e) {
            // 깨진 줄 — 건너뛴다. 메시지에 원문 조각이 있어 남기지 않는다
        }
    }

    /** 한 줄에서 찾은 것. */
    private static final class Found {
        String type = "";
        String operation = "";
        Optional<Instant> at = Optional.empty();
        Optional<String> taskId = Optional.empty();
        Optional<String> notice = Optional.empty();
        final Map<String, Call> calls = new LinkedHashMap<>();
        final Map<String, String> stops = new LinkedHashMap<>();
        final List<String> answered = new ArrayList<>();
        final List<String> failed = new ArrayList<>();
    }

    private void object(JsonParser p) {
        Found found = new Found();
        for (String key = p.nextName(); key != null; key = p.nextName()) {
            p.nextToken();
            switch (key) {
                case "type" -> found.type = StreamingJson.string(p).orElse("");
                case "operation" -> found.operation = StreamingJson.string(p).orElse("");
                case "timestamp" -> found.at = StreamingJson.string(p).flatMap(SubagentFiles::instant);
                case "content" -> found.notice = noticeText(p);
                case "message" -> message(p, found);
                case "toolUseResult" -> found.taskId = backgroundId(p);
                case "attachment" -> found.notice = attachedNotice(p);
                default -> p.skipChildren();
            }
        }
        switch (found.type) {
            case "attachment" -> found.notice.ifPresent(this::noticed);
            case "assistant" -> {
                for (Map.Entry<String, Call> call : found.calls.entrySet()) {
                    pending.put(call.getKey(), new Call(call.getValue().label(), found.at));
                }
                stopping.putAll(found.stops);
            }
            case "user" -> {
                launched(found);
                stopped(found);
                found.notice.ifPresent(this::noticed);
            }
            case "queue-operation" -> {
                if (found.operation.equals("enqueue")) {
                    found.notice.ifPresent(this::noticed);
                }
            }
            default -> {}
        }
    }

    private void launched(Found found) {
        if (found.taskId.isEmpty() || found.answered.size() != 1) {
            return;
        }
        String taskId = found.taskId.get();
        Call call = pending.remove(found.answered.getFirst());
        if (done.containsKey(taskId)) {
            return;
        }
        Command command = call == null
                ? new Command(taskId, found.at)
                : new Command(call.label(), call.at().or(() -> found.at));
        running.put(taskId, command);
    }

    private void stopped(Found found) {
        for (String answered : found.answered) {
            String task = stopping.remove(answered);
            if (task != null && !found.failed.contains(answered)) {
                finish(task);
            }
        }
    }

    private void finish(String task) {
        running.remove(task);
        done.put(task, Boolean.TRUE);
    }

    private void noticed(String text) {
        Matcher notices = NOTICE.matcher(text);
        while (notices.find()) {
            String body = notices.group(1);
            Matcher id = TASK_ID.matcher(body);
            if (id.find() && STATUS.matcher(body).find()) {
                finish(id.group(1));
            }
        }
    }

    // 글자 값이 알림으로 시작할 때만 문자열로 만든다(대기열 줄의 content · 사용자 줄의 message.content)
    private static Optional<String> noticeText(JsonParser p) {
        if (p.currentToken() == JsonToken.VALUE_STRING && p.getStringLength() <= MAX_LINE) {
            String text = p.getValueAsString();
            if (text.stripLeading().startsWith(NOTIFICATION_START)) {
                return Optional.of(text);
            }
            return Optional.empty();
        }
        p.skipChildren();
        return Optional.empty();
    }

    // 첨부 줄의 알림: 출처가 작업 알림이고 prompt 가 알림으로 시작할 때만(사용자가 대기열에 넣은 글은 보지 않는다)
    private static Optional<String> attachedNotice(JsonParser p) {
        Optional<String> prompt = Optional.empty();
        boolean fromTask = false;
        if (StreamingJson.enterObject(p)) {
            for (String key = p.nextName(); key != null; key = p.nextName()) {
                p.nextToken();
                switch (key) {
                    case "prompt" -> prompt = noticeText(p);
                    case "commandMode" -> fromTask |= StreamingJson.string(p).equals(Optional.of(TASK_NOTIFICATION));
                    case "origin" -> fromTask |= originKind(p).equals(Optional.of(TASK_NOTIFICATION));
                    default -> p.skipChildren();
                }
            }
        }
        return fromTask ? prompt : Optional.empty();
    }

    private static Optional<String> originKind(JsonParser p) {
        Optional<String> kind = Optional.empty();
        if (StreamingJson.enterObject(p)) {
            for (String key = p.nextName(); key != null; key = p.nextName()) {
                p.nextToken();
                if (key.equals("kind")) {
                    kind = StreamingJson.string(p);
                } else {
                    p.skipChildren();
                }
            }
        }
        return kind;
    }

    private static Optional<String> backgroundId(JsonParser p) {
        Optional<String> id = Optional.empty();
        if (StreamingJson.enterObject(p)) {
            for (String key = p.nextName(); key != null; key = p.nextName()) {
                p.nextToken();
                if (key.equals("backgroundTaskId")) {
                    id = StreamingJson.string(p)
                            .filter(text -> text.matches("[A-Za-z0-9_-]{1," + RunningTask.MAX_ID + "}"));
                } else {
                    p.skipChildren();
                }
            }
        }
        return id;
    }

    private static void message(JsonParser p, Found found) {
        if (!StreamingJson.enterObject(p)) {
            return;
        }
        for (String key = p.nextName(); key != null; key = p.nextName()) {
            p.nextToken();
            if (!key.equals("content")) {
                p.skipChildren();
            } else if (p.currentToken() == JsonToken.START_ARRAY) {
                for (Optional<JsonToken> token = StreamingJson.nextElement(p);
                        token.isPresent();
                        token = StreamingJson.nextElement(p)) {
                    block(p, found);
                }
            } else {
                found.notice = noticeText(p);
            }
        }
    }

    private static void block(JsonParser p, Found found) {
        if (!StreamingJson.enterObject(p)) {
            return;
        }
        String type = "";
        Optional<String> id = Optional.empty();
        Optional<String> name = Optional.empty();
        Optional<String> answered = Optional.empty();
        Input input = Input.NONE;
        boolean error = false;
        for (String key = p.nextName(); key != null; key = p.nextName()) {
            p.nextToken();
            switch (key) {
                case "type" -> type = StreamingJson.string(p).orElse("");
                case "id" -> id = StreamingJson.string(p);
                case "name" -> name = StreamingJson.string(p);
                case "tool_use_id" -> answered = StreamingJson.string(p);
                case "input" -> input = input(p);
                case "is_error" -> error = p.currentToken() == JsonToken.VALUE_TRUE;
                default -> p.skipChildren();
            }
        }
        if (type.equals("tool_use") && id.isPresent()) {
            String use = id.get();
            Input given = input;
            switch (name.orElse("")) {
                case "Bash" ->
                    given.label().ifPresent(label -> found.calls.put(use, new Call(label, Optional.empty())));
                case "TaskStop", "KillShell" -> given.task().ifPresent(task -> found.stops.put(use, task));
                default -> {}
            }
        } else if (type.equals("tool_result") && answered.isPresent()) {
            found.answered.add(answered.get());
            if (error) {
                found.failed.add(answered.get());
            }
        }
    }

    /** 도구 입력에서 쓰는 것: Bash 의 보일 이름, 멈추기의 작업 ID. */
    private record Input(Optional<String> label, Optional<String> task) {
        static final Input NONE = new Input(Optional.empty(), Optional.empty());
    }

    // 보일 이름: 설명, 없으면 명령 첫 줄. 비밀값을 가리고 한 줄로 줄인다
    private static Input input(JsonParser p) {
        Optional<String> description = Optional.empty();
        Optional<String> command = Optional.empty();
        Optional<String> task = Optional.empty();
        if (StreamingJson.enterObject(p)) {
            for (String key = p.nextName(); key != null; key = p.nextName()) {
                p.nextToken();
                switch (key) {
                    case "description" -> description = StreamingJson.string(p);
                    case "command" -> command = StreamingJson.string(p).map(BackgroundCommands::firstLine);
                    case "task_id", "shell_id" ->
                        task = StreamingJson.string(p)
                                .filter(text -> text.matches("[A-Za-z0-9_-]{1," + RunningTask.MAX_ID + "}"));
                    default -> p.skipChildren();
                }
            }
        }
        Optional<String> fallback = command;
        return new Input(
                description.flatMap(SubagentFiles::shown).or(() -> fallback.flatMap(SubagentFiles::shown)), task);
    }

    private static String firstLine(String command) {
        String stripped = command.strip();
        int end = stripped.indexOf('\n');
        return end < 0 ? stripped : stripped.substring(0, end);
    }

    private static boolean contains(byte[] line, int length, byte[] wanted) {
        int last = length - wanted.length;
        outer:
        for (int i = 0; i <= last; i++) {
            if (line[i] != wanted[0]) {
                continue;
            }
            for (int j = 1; j < wanted.length; j++) {
                if (line[i + j] != wanted[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }
}
