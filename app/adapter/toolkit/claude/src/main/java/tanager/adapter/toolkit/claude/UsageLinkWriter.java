package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.lang.System.Logger.Level;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import tanager.adapter.toolkit.claude.StatusLineCommand.Interpreter;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.UsageLink;
import tanager.application.port.out.UsageLinkState;
import tanager.application.port.out.UsageSetup;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/**
 * Claude Code 사용률 자동 연결(#390, ADR-0025) — <b>toolkit 어댑터에서 파일을 쓰는 유일한 클래스</b>다(architecture.md 의 예외, ArchUnit
 * {@code toolkitAdaptersDoNotWriteFiles}). 그 환경의 사용자 폴더({@code CLAUDE_CONFIG_DIR} 포함)의 {@code settings.json} 과 상태줄
 * 스크립트만 건드린다. 판정 · 글 고치기는 {@link UsageLinks} · {@link StatusLineCommand} 의 순수 함수다.
 *
 * <ul>
 *   <li>{@code statusLine} 이 없으면 사용률을 남기는 새 스크립트({@code tanager-statusline.*})를 만들고 {@code statusLine} 키 하나를 더한다.
 *       {@code settings.json} 이 없으면 그 키만 든 파일을 만든다.
 *   <li>{@code statusLine} 이 스크립트 파일 하나를 부르면 그 스크립트의 입력 줄 다음에 한 줄을 넣는다. {@code settings.json} 은 고치지 않는다.
 *   <li>이미 한 줄이 있으면(연결됨) 아무것도 쓰지 않는다. 인라인 명령 · 없는 스크립트 · 모르는 언어는 안내만(쓰지 않음).
 * </ul>
 *
 * <p>안전장치: 사용자 폴더가 없으면 만들지 않는다. 깨진 JSON · 링크(보통 파일이 아님)는 쓰지 않는다. 고치기 직전에 다시 읽어 처음 읽은 것과 다르면
 * (Claude Code 가 같은 순간 썼다) 쓰지 않고 {@link UsageLinkState#BUSY}. {@code settings.json} 은 같은 폴더의 임시 파일에 쓴 뒤 원자적으로
 * 바꿔치기한다. 이미 있는 스크립트는 같은 파일에 다시 쓴다 — 바꿔치기하면 실행 권한(+x)을 잃는다(Windows 에서 {@code \\wsl.localhost} 로 바꿔치기한
 * 파일이 644 가 되는 것을 확인, 2026-12-04). 백업 파일은 만들지 않는다(사용자 결정 2026-12-04). 파일 내용은 로그에 남기지 않는다.
 */
final class UsageLinkWriter {
    private static final System.Logger LOG = System.getLogger(UsageLinkWriter.class.getName());
    private static final String SETTINGS = "settings.json";
    /** 설정 · 스크립트가 이보다 크면 다른 파일이다 — 읽지 않는다. */
    private static final long MAX_BYTES = 1024 * 1024;

    private static final byte[] BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    /** 바꾸기 직전에 부른다 — 테스트가 경쟁(다른 프로그램의 쓰기)을 끼워 넣는 자리다. */
    @FunctionalInterface
    interface BeforeReplace {
        void run(Path target) throws IOException;
    }

    private final BeforeReplace beforeReplace;

    UsageLinkWriter() {
        this(target -> {});
    }

    UsageLinkWriter(BeforeReplace beforeReplace) {
        this.beforeReplace = Objects.requireNonNull(beforeReplace, "beforeReplace");
    }

    /** 지금 상태 — 아무것도 쓰지 않는다. */
    UsageLink inspect(ProviderQuery query) {
        return run(query, false);
    }

    /** 연결 안 됐고 안전하게 할 수 있으면 연결한다. */
    UsageLink connect(ProviderQuery query) {
        return run(query, true);
    }

    private UsageLink run(ProviderQuery query, boolean write) {
        Objects.requireNonNull(query, "query");
        ShellEnvironment env = query.env();
        try {
            Optional<Plan> plan = plan(query);
            if (plan.isEmpty()) {
                return UsageLink.of(env, UsageLinkState.NO_USER_DIR);
            }
            return switch (plan.get()) {
                case Plan.Guide(UsageLinkState state) -> UsageLink.of(env, state);
                case Plan.Change change -> apply(env, change, write);
            };
        } catch (Busy e) {
            return UsageLink.of(env, UsageLinkState.BUSY);
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.WARNING, "Claude 사용률을 연결하지 못했다: {0}", e.getClass().getSimpleName());
            return UsageLink.of(env, UsageLinkState.FAILED);
        }
    }

    /** 읽은 것과 할 일. 사용자 폴더가 없으면 empty. */
    private Optional<Plan> plan(ProviderQuery query) throws IOException {
        ClaudeLocations locations = ClaudeFiles.locations(query);
        if (locations.userDir().isEmpty() || locations.usageFile().isEmpty()) {
            return Optional.empty();
        }
        Location userDir = locations.userDir().get();
        if (!Files.isDirectory(userDir.host())) {
            return Optional.empty();
        }
        String usage = slashed(locations.usageFile().get().env());
        Optional<Location> settings = userDir.child(SETTINGS);
        if (settings.isEmpty()) {
            return Optional.of(new Plan.Guide(UsageLinkState.FAILED));
        }
        Optional<Text> settingsText = read(settings.get().host());
        if (settingsText.isPresent() && settingsText.get().text().isEmpty()) {
            return Optional.of(new Plan.Guide(UsageLinkState.BROKEN_SETTINGS));
        }
        Optional<UsageLinks.StatusLine> statusLine = settingsText.isEmpty()
                ? Optional.of(new UsageLinks.StatusLine.Missing())
                : UsageLinks.statusLine(settingsText.get().text().get());
        if (statusLine.isEmpty()) {
            return Optional.of(new Plan.Guide(UsageLinkState.BROKEN_SETTINGS));
        }
        return Optional.of(
                switch (statusLine.get()) {
                    case UsageLinks.StatusLine.Missing _ -> fresh(query, userDir, settings.get(), settingsText, usage);
                    case UsageLinks.StatusLine.Other _ -> new Plan.Guide(UsageLinkState.INLINE_COMMAND);
                    case UsageLinks.StatusLine.Command(String command) -> existing(query, command, usage);
                });
    }

    // statusLine 이 없다 — 새 스크립트(이미 있으면 그것)와 statusLine 키
    private Plan fresh(
            ProviderQuery query, Location userDir, Location settings, Optional<Text> settingsText, String usage)
            throws IOException {
        UsageSetup setup = ClaudeUsageSource.recommended(query.env(), userDir.env(), usage);
        String scriptName = setup.scriptFile().substring(setup.scriptFile().lastIndexOf('/') + 1);
        Optional<Location> script = userDir.child(scriptName);
        if (script.isEmpty()) {
            return new Plan.Guide(UsageLinkState.FAILED);
        }
        String command = switch (setup.shell()) {
            case BASH -> UsageScripts.bashCommand(setup.scriptFile());
            case POWERSHELL -> UsageScripts.powerShellCommand(setup.scriptFile());
        };
        Optional<Text> current = read(script.get().host());
        Optional<Edit> scriptEdit;
        if (current.isEmpty()) {
            scriptEdit = Optional.of(new Edit(script.get().host(), Optional.empty(), newScript(setup)));
        } else if (current.get().text().isEmpty()) {
            return new Plan.Guide(UsageLinkState.UNKNOWN_SCRIPT);
        } else if (UsageLinks.hasLine(current.get().text().get(), usage)) {
            scriptEdit = Optional.empty();
        } else {
            Optional<String> edited = UsageLinks.withLine(current.get().text().get(), setup.shell(), usage);
            if (edited.isEmpty()) {
                return new Plan.Guide(UsageLinkState.UNKNOWN_SCRIPT);
            }
            scriptEdit = Optional.of(
                    new Edit(script.get().host(), current, current.get().encode(edited.get())));
        }
        String before = settingsText.flatMap(Text::text).orElse("");
        Optional<String> after = UsageLinks.withStatusLine(before, command);
        if (after.isEmpty()) {
            return new Plan.Guide(UsageLinkState.BROKEN_SETTINGS);
        }
        byte[] settingsBytes =
                settingsText.map(t -> t.encode(after.get())).orElse(after.get().getBytes(StandardCharsets.UTF_8));
        return new Plan.Change(scriptEdit, Optional.of(new Edit(settings.host(), settingsText, settingsBytes)));
    }

    // statusLine 이 있다 — 그 스크립트에 한 줄. settings.json 은 그대로
    private Plan existing(ProviderQuery query, String command, String usage) throws IOException {
        Map<String, String> variables = new HashMap<>(query.variables());
        variables.put("HOME", query.home().path());
        StatusLineCommand parsed = StatusLineCommand.parse(command, query.env().family(), variables);
        if (!(parsed instanceof StatusLineCommand.Script(String raw, Interpreter interpreter))) {
            return new Plan.Guide(UsageLinkState.INLINE_COMMAND);
        }
        if (interpreter == Interpreter.OTHER) {
            return new Plan.Guide(UsageLinkState.UNKNOWN_SCRIPT);
        }
        Optional<Path> host = WorkspacePath.of(query.env(), raw).value().flatMap(query.host());
        if (host.isEmpty()) {
            return new Plan.Guide(UsageLinkState.INLINE_COMMAND);
        }
        Optional<Text> current = read(host.get());
        if (current.isEmpty()) {
            return new Plan.Guide(UsageLinkState.SCRIPT_MISSING);
        }
        if (current.get().text().isEmpty()) {
            return new Plan.Guide(UsageLinkState.UNKNOWN_SCRIPT);
        }
        String text = current.get().text().get();
        if (UsageLinks.hasLine(text, usage)) {
            return new Plan.Change(Optional.empty(), Optional.empty());
        }
        Optional<UsageSetup.Shell> shell = switch (interpreter) {
            case BASH -> Optional.of(UsageSetup.Shell.BASH);
            case POWERSHELL -> Optional.of(UsageSetup.Shell.POWERSHELL);
            case DIRECT, OTHER -> UsageLinks.shellOf(host.get().getFileName().toString(), text);
        };
        Optional<String> edited = shell.flatMap(s -> UsageLinks.withLine(text, s, usage));
        if (edited.isEmpty()) {
            return new Plan.Guide(UsageLinkState.UNKNOWN_SCRIPT);
        }
        return new Plan.Change(
                Optional.of(new Edit(host.get(), current, current.get().encode(edited.get()))), Optional.empty());
    }

    // 새 PowerShell 스크립트는 BOM 을 붙인다 — 5.1 은 BOM 없는 파일을 시스템 코드 페이지로 읽어 한글 경로가 깨진다
    private static byte[] newScript(UsageSetup setup) {
        byte[] body = setup.script().getBytes(StandardCharsets.UTF_8);
        return switch (setup.shell()) {
            case BASH -> body;
            case POWERSHELL -> concat(BOM, body);
        };
    }

    /** 할 일. */
    private sealed interface Plan {
        /** 쓰지 않는다 — 그 상태를 알린다. */
        record Guide(UsageLinkState state) implements Plan {}

        /** 스크립트 · 설정 고치기. 둘 다 없으면 이미 연결됐다. */
        record Change(Optional<Edit> script, Optional<Edit> settings) implements Plan {}
    }

    // 스크립트를 먼저 쓴다 — 설정만 들어가고 부를 스크립트가 없는 채로 끝나지 않게
    private UsageLink apply(ShellEnvironment env, Plan.Change change, boolean write) throws IOException {
        if (change.script().isEmpty() && change.settings().isEmpty()) {
            return UsageLink.of(env, UsageLinkState.CONNECTED);
        }
        for (Edit edit : Stream.concat(change.script().stream(), change.settings().stream())
                .toList()) {
            if (edit.before().isPresent() && !Files.isRegularFile(edit.file(), LinkOption.NOFOLLOW_LINKS)) {
                return UsageLink.of(env, UsageLinkState.LINKED_FILE);
            }
        }
        if (!write) {
            return UsageLink.of(env, UsageLinkState.NOT_CONNECTED);
        }
        if (change.script().isPresent()) {
            Edit script = change.script().get();
            if (script.before().isEmpty()) {
                create(script);
            } else {
                rewrite(script);
            }
        }
        if (change.settings().isPresent()) {
            Edit settings = change.settings().get();
            if (settings.before().isEmpty()) {
                create(settings);
            } else {
                replace(settings);
            }
        }
        LOG.log(Level.INFO, "Claude 사용률을 연결했다: {0}", env);
        return new UsageLink(env, UsageLinkState.CONNECTED, true);
    }

    /** 고칠 파일 하나: 읽은 것(없던 파일이면 empty)과 쓸 바이트. */
    private record Edit(Path file, Optional<Text> before, byte[] after) {}

    // 없던 파일 — 임시 파일에 쓰고 옮긴다. 그사이 생겼으면 덮지 않는다
    private void create(Edit edit) throws IOException {
        Path temp = temp(edit.file(), edit.after());
        try {
            beforeReplace.run(edit.file());
            Files.move(temp, edit.file());
        } catch (FileAlreadyExistsException e) {
            throw new Busy();
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    // 있던 설정 — 다시 읽어 같을 때만 임시 파일로 원자적 바꿔치기
    private void replace(Edit edit) throws IOException {
        Path temp = temp(edit.file(), edit.after());
        try {
            beforeReplace.run(edit.file());
            unchanged(edit);
            try {
                Files.move(temp, edit.file(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, edit.file(), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    // 있던 스크립트 — 실행 권한 · 소유자를 지키려 같은 파일에 다시 쓴다(수 KB 를 한 번에)
    private void rewrite(Edit edit) throws IOException {
        beforeReplace.run(edit.file());
        unchanged(edit);
        try {
            Files.write(edit.file(), edit.after(), StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (NoSuchFileException e) {
            throw new Busy();
        }
    }

    private static void unchanged(Edit edit) throws IOException {
        byte[] now;
        try {
            now = Files.readAllBytes(edit.file());
        } catch (NoSuchFileException e) {
            throw new Busy();
        }
        if (!Arrays.equals(now, edit.before().orElseThrow().bytes())) {
            throw new Busy();
        }
    }

    private static Path temp(Path target, byte[] bytes) throws IOException {
        Path temp = target.resolveSibling("." + target.getFileName() + "." + UUID.randomUUID() + ".tanager.tmp");
        Files.write(temp, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        return temp;
    }

    /**
     * 읽은 파일. {@code text} 는 UTF-8(BOM 을 뗀 것)로 읽혔을 때만 있다.
     *
     * @param bom 앞에 UTF-8 BOM 이 있었나 — 고쳐 쓸 때 그대로 둔다
     */
    private record Text(byte[] bytes, Optional<String> text, boolean bom) {
        byte[] encode(String edited) {
            byte[] body = edited.getBytes(StandardCharsets.UTF_8);
            return bom ? concat(BOM, body) : body;
        }
    }

    // 없으면 empty. 너무 크거나 UTF-8 이 아니거나 읽을 수 없는 링크면 text 가 빈 Text
    private static Optional<Text> read(Path file) throws IOException {
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        if (Files.isRegularFile(file) && Files.size(file) > MAX_BYTES) {
            return Optional.of(new Text(new byte[0], Optional.empty(), false));
        }
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (NoSuchFileException e) {
            // 가리키는 곳이 없는 링크 — 고칠 수 있는 파일이 아니다
            return Optional.of(new Text(new byte[0], Optional.empty(), false));
        }
        boolean bom = bytes.length >= 3 && bytes[0] == BOM[0] && bytes[1] == BOM[1] && bytes[2] == BOM[2];
        int from = bom ? 3 : 0;
        try {
            String text = StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, from, bytes.length - from))
                    .toString();
            return Optional.of(new Text(bytes, Optional.of(text), bom));
        } catch (CharacterCodingException e) {
            return Optional.of(new Text(bytes, Optional.empty(), bom));
        }
    }

    private static byte[] concat(byte[] head, byte[] tail) {
        byte[] out = Arrays.copyOf(head, head.length + tail.length);
        System.arraycopy(tail, 0, out, head.length, tail.length);
        return out;
    }

    // Claude Code 는 Windows 에서도 명령을 Git Bash 로 돌릴 수 있어 역슬래시를 쓰지 않는다(ClaudeUsageSource 와 같다)
    private static String slashed(WorkspacePath path) {
        return ClaudeUsageSource.slashed(path);
    }

    /** 고치는 사이 다른 프로그램이 파일을 바꿨다. */
    private static final class Busy extends IOException {
        private static final long serialVersionUID = 1L;
    }
}
