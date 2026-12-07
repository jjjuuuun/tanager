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
import java.nio.file.attribute.PosixFileAttributeView;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import tanager.adapter.toolkit.claude.StatusLineCommand.Interpreter;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.UsageLink;
import tanager.application.port.out.UsageLinkState;
import tanager.application.port.out.UsageSetup;
import tanager.domain.history.OsFamily;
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
 *   <li>{@code statusLine} 이 스크립트 파일 하나를 부르면 그 스크립트의 입력 줄 다음에 빠진 줄(사용률 · 대화별 컨텍스트, #376)을 넣는다. {@code
 *       settings.json} 은 고치지 않는다. #390 의 옛 연결(사용률 줄만)이면 컨텍스트 줄만 더한다 — 있던 줄은 건드리지 않는다.
 *   <li>두 줄이 다 있으면(연결됨) 아무것도 쓰지 않는다. 인라인 명령 · 없는 스크립트 · 모르는 언어는 안내만(쓰지 않음).
 * </ul>
 *
 * <p>안전장치: 사용자 폴더가 없으면 만들지 않는다. 깨진 JSON · 링크(보통 파일이 아님) · 홈과 사용자 폴더 밖의 스크립트는 쓰지 않는다. 고치기 직전에 다시
 * 읽어 처음 읽은 것과 다르면(Claude Code 가 같은 순간 썼다) 쓰지 않고 {@link UsageLinkState#BUSY}. 있던 파일은 모두 같은 폴더의 임시 파일에 쓴 뒤
 * 원자적으로 바꿔치기한다 — 도는 셸이 반쯤 쓴 스크립트를 읽거나 중간에 실패해 잘린 파일이 남지 않는다(#390 리뷰 B1). 원래 파일의 권한은 이렇게 지킨다.
 *
 * <ul>
 *   <li>앱이 그 파일시스템의 권한을 다룰 수 없으면(Windows 앱이 {@code \\wsl.localhost} 의 파일을 바꿀 때 — 바꿔치기하면 644 가 된다, 2026-12-04
 *       실측) 그 환경 안에서 권한 복사 + rename 한다({@link ProviderQuery#replace()}, WSL 은 {@code chmod --reference} · {@code mv}).
 *   <li>앱이 권한을 다룰 수 있으면(POSIX) 임시 파일에 원래 권한을 입히고 바꿔치기한다.
 *   <li>둘 다 안 되면 Windows 파일(실행 권한이 없다) · 해석기로 부르는 스크립트 · {@code settings.json} 은 그냥 바꿔치기하고, 실행 권한으로 바로 부르는 리눅스
 *       스크립트는 고치지 않는다({@link UsageLinkState#EXECUTABLE_SCRIPT}).
 * </ul>
 *
 * <p>백업 파일은 만들지 않는다(사용자 결정 2026-12-04). 파일 내용은 로그에 남기지 않는다.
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
    private final Predicate<Path> posixModes;

    UsageLinkWriter() {
        this(target -> {});
    }

    UsageLinkWriter(BeforeReplace beforeReplace) {
        this(beforeReplace, UsageLinkWriter::posix);
    }

    /** @param posixModes 앱이 그 파일의 권한(POSIX)을 읽고 쓸 수 있나 — 테스트가 Windows 앱의 {@code \\wsl.localhost} 를 흉내 내는 자리다 */
    UsageLinkWriter(BeforeReplace beforeReplace, Predicate<Path> posixModes) {
        this.beforeReplace = Objects.requireNonNull(beforeReplace, "beforeReplace");
        this.posixModes = Objects.requireNonNull(posixModes, "posixModes");
    }

    private static boolean posix(Path file) {
        return Files.getFileAttributeView(file, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) != null;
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
                case Plan.Change change -> apply(query, change, write);
            };
        } catch (Busy e) {
            return UsageLink.of(env, UsageLinkState.BUSY);
        } catch (Unsupported e) {
            return UsageLink.of(env, UsageLinkState.REPLACE_UNSUPPORTED);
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
        Optional<Location> contextDir = locations.contextDir();
        Optional<Location> settings = userDir.child(SETTINGS);
        if (settings.isEmpty() || contextDir.isEmpty()) {
            return Optional.of(new Plan.Guide(UsageLinkState.FAILED));
        }
        String context = slashed(contextDir.get().env());
        Optional<Text> settingsText = read(settings.get().host());
        if (settingsText.isPresent() && settingsText.get().link()) {
            return Optional.of(new Plan.Guide(UsageLinkState.LINKED_FILE));
        }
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
                    case UsageLinks.StatusLine.Missing _ ->
                        fresh(query, userDir, settings.get(), settingsText, new Lines(usage, context));
                    case UsageLinks.StatusLine.Other _ -> new Plan.Guide(UsageLinkState.INLINE_COMMAND);
                    case UsageLinks.StatusLine.Command(String command) ->
                        existing(query, userDir.env(), command, new Lines(usage, context));
                });
    }

    // statusLine 이 없다 — 새 스크립트(이미 있으면 그것)와 statusLine 키
    private Plan fresh(
            ProviderQuery query, Location userDir, Location settings, Optional<Text> settingsText, Lines lines)
            throws IOException {
        UsageSetup setup = ClaudeUsageSource.recommended(query.env(), userDir.env(), lines.usage(), lines.context());
        String scriptName = setup.scriptFile().substring(setup.scriptFile().lastIndexOf('/') + 1);
        Optional<Location> script = userDir.child(scriptName);
        if (script.isEmpty()) {
            return new Plan.Guide(UsageLinkState.FAILED);
        }
        Optional<String> command = switch (setup.shell()) {
            case BASH -> Optional.of(UsageScripts.bashCommand(setup.scriptFile()));
            case POWERSHELL -> UsageScripts.powerShellCommandFor(setup.scriptFile());
        };
        if (command.isEmpty()) {
            return new Plan.Guide(UsageLinkState.UNQUOTABLE_PATH);
        }
        Optional<Text> current = read(script.get().host());
        Optional<Edit> scriptEdit;
        if (current.isEmpty()) {
            scriptEdit = Optional.of(Edit.created(script.get(), newScript(setup)));
        } else if (current.get().link()) {
            return new Plan.Guide(UsageLinkState.LINKED_FILE);
        } else if (current.get().text().isEmpty()) {
            return new Plan.Guide(UsageLinkState.UNKNOWN_SCRIPT);
        } else if (lines.in(current.get().text().get())) {
            scriptEdit = Optional.empty();
        } else {
            Optional<String> edited = lines.into(current.get().text().get(), setup.shell());
            if (edited.isEmpty()) {
                return new Plan.Guide(UsageLinkState.UNKNOWN_SCRIPT);
            }
            Optional<byte[]> bytes = encode(current.get(), edited.get(), setup.shell(), lines);
            if (bytes.isEmpty()) {
                return new Plan.Guide(UsageLinkState.SCRIPT_ENCODING);
            }
            // 우리 스크립트는 해석기(bash · powershell -File)로 부른다 — 실행 권한이 없어도 돈다
            scriptEdit = Optional.of(new Edit(
                    script.get(),
                    current,
                    bytes.get(),
                    how(query, script.get(), false).orElseThrow()));
        }
        String before = settingsText.flatMap(Text::text).orElse("");
        Optional<String> after = UsageLinks.withStatusLine(before, command.get());
        if (after.isEmpty()) {
            return new Plan.Guide(UsageLinkState.BROKEN_SETTINGS);
        }
        if (settingsText.isEmpty()) {
            return new Plan.Change(
                    scriptEdit, Optional.of(Edit.created(settings, after.get().getBytes(StandardCharsets.UTF_8))));
        }
        // settings.json 은 실행하지 않는다
        return new Plan.Change(
                scriptEdit,
                Optional.of(new Edit(
                        settings,
                        settingsText,
                        settingsText.get().encode(after.get()),
                        how(query, settings, false).orElseThrow())));
    }

    // statusLine 이 있다 — 그 스크립트에 빠진 줄. settings.json 은 그대로
    private Plan existing(ProviderQuery query, WorkspacePath userDir, String command, Lines lines) throws IOException {
        Map<String, String> variables = new HashMap<>(query.variables());
        variables.put("HOME", query.home().path());
        StatusLineCommand parsed = StatusLineCommand.parse(command, query.env().family(), variables);
        if (!(parsed instanceof StatusLineCommand.Script(String raw, Interpreter interpreter))) {
            return new Plan.Guide(UsageLinkState.INLINE_COMMAND);
        }
        if (interpreter == Interpreter.OTHER) {
            return new Plan.Guide(UsageLinkState.UNKNOWN_SCRIPT);
        }
        Optional<WorkspacePath> envPath = WorkspacePath.of(query.env(), raw).value();
        Optional<Path> host = envPath.flatMap(query.host());
        if (envPath.isEmpty() || host.isEmpty()) {
            return new Plan.Guide(UsageLinkState.INLINE_COMMAND);
        }
        Optional<Text> current = read(host.get());
        if (current.isEmpty()) {
            return new Plan.Guide(UsageLinkState.SCRIPT_MISSING);
        }
        if (current.get().link()) {
            return new Plan.Guide(UsageLinkState.LINKED_FILE);
        }
        if (current.get().text().isEmpty()) {
            return new Plan.Guide(UsageLinkState.UNKNOWN_SCRIPT);
        }
        String text = current.get().text().get();
        if (lines.in(text)) {
            return new Plan.Change(Optional.empty(), Optional.empty());
        }
        // 다른 사용자도 쓸 수 있는 곳(/usr/local/bin 등)의 스크립트는 고치지 않는다
        if (!under(envPath.get(), query.home()) && !under(envPath.get(), userDir)) {
            return new Plan.Guide(UsageLinkState.SCRIPT_OUTSIDE);
        }
        Optional<UsageSetup.Shell> shell = switch (interpreter) {
            case BASH -> Optional.of(UsageSetup.Shell.BASH);
            case POWERSHELL -> Optional.of(UsageSetup.Shell.POWERSHELL);
            case DIRECT -> UsageLinks.shellOf(host.get().getFileName().toString(), text);
            case OTHER -> throw new IllegalStateException("다른 해석기는 앞에서 걸렀다");
        };
        Optional<String> edited = shell.flatMap(s -> lines.into(text, s));
        if (edited.isEmpty()) {
            return new Plan.Guide(UsageLinkState.UNKNOWN_SCRIPT);
        }
        Optional<byte[]> bytes = encode(current.get(), edited.get(), shell.get(), lines);
        if (bytes.isEmpty()) {
            return new Plan.Guide(UsageLinkState.SCRIPT_ENCODING);
        }
        Location script = new Location(envPath.get(), host.get());
        Optional<Replace> how = how(query, script, interpreter == Interpreter.DIRECT);
        if (how.isEmpty()) {
            return new Plan.Guide(UsageLinkState.EXECUTABLE_SCRIPT);
        }
        return new Plan.Change(Optional.of(new Edit(script, current, bytes.get(), how.get())), Optional.empty());
    }

    // path 가 dir 이거나 그 아래인가 — 환경의 경로 규칙(Windows 는 대소문자 무시)으로 본다
    private static boolean under(WorkspacePath path, WorkspacePath dir) {
        for (Optional<WorkspacePath> at = Optional.of(path);
                at.isPresent();
                at = at.get().parent()) {
            if (at.get().equals(dir)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 있던 파일을 바꾸는 방법. 권한을 지킬 수 없는데 실행 권한이 있어야 도는 스크립트면 empty.
     *
     * @param runsDirectly 상태줄이 해석기 없이 그 파일을 바로 실행한다 — 리눅스에서는 실행 권한이 있어야 한다
     */
    private Optional<Replace> how(ProviderQuery query, Location file, boolean runsDirectly) {
        if (query.replace().handles(file.env())) {
            return Optional.of(Replace.INSIDE);
        }
        if (posixModes.test(file.host())) {
            return Optional.of(Replace.POSIX);
        }
        if (runsDirectly && query.env().family() != OsFamily.WINDOWS) {
            return Optional.empty();
        }
        return Optional.of(Replace.PLAIN);
    }

    /**
     * 고친 스크립트의 바이트. 있던 BOM 은 그대로 둔다. Windows PowerShell 5.1 은 BOM 없는 파일을 시스템 코드 페이지로 읽으므로, BOM 없는 PowerShell
     * 스크립트에 ASCII 밖 경로를 넣을 때는 원래 ASCII 뿐이면 BOM 을 붙이고(뜻이 그대로다), 아니면 empty — 고치지 않는다(#390 리뷰 R3).
     */
    private static Optional<byte[]> encode(Text current, String edited, UsageSetup.Shell shell, Lines lines) {
        if (shell != UsageSetup.Shell.POWERSHELL || current.bom() || ascii(lines.usage() + lines.context())) {
            return Optional.of(current.encode(edited));
        }
        if (ascii(current.text().orElse(""))) {
            return Optional.of(concat(BOM, edited.getBytes(StandardCharsets.UTF_8)));
        }
        return Optional.empty();
    }

    private static boolean ascii(String text) {
        return text.chars().allMatch(c -> c < 0x80);
    }

    // 새 PowerShell 스크립트는 BOM 을 붙인다 — 5.1 은 BOM 없는 파일을 시스템 코드 페이지로 읽어 한글 경로가 깨진다
    private static byte[] newScript(UsageSetup setup) {
        byte[] body = setup.script().getBytes(StandardCharsets.UTF_8);
        return switch (setup.shell()) {
            case BASH -> body;
            case POWERSHELL -> concat(BOM, body);
        };
    }

    /**
     * 스크립트에 있어야 할 두 줄의 경로(그 환경의 경로, 슬래시) — 사용률 파일과 대화별 컨텍스트 폴더(#376). 둘 다 있어야 연결됨이고, 빠진 줄만 넣는다 —
     * #390 의 옛 연결(사용률 줄만)은 컨텍스트 줄이 더해진다.
     */
    private record Lines(String usage, String context) {
        boolean in(String script) {
            return UsageLinks.connected(script, usage, context);
        }

        Optional<String> into(String script, UsageSetup.Shell shell) {
            return UsageLinks.withLines(script, shell, usage, context);
        }
    }

    /** 할 일. */
    private sealed interface Plan {
        /** 쓰지 않는다 — 그 상태를 알린다. */
        record Guide(UsageLinkState state) implements Plan {}

        /** 스크립트 · 설정 고치기. 둘 다 없으면 이미 연결됐다. */
        record Change(Optional<Edit> script, Optional<Edit> settings) implements Plan {}
    }

    // 스크립트를 먼저 쓴다 — 설정만 들어가고 부를 스크립트가 없는 채로 끝나지 않게
    private UsageLink apply(ProviderQuery query, Plan.Change change, boolean write) throws IOException {
        ShellEnvironment env = query.env();
        if (change.script().isEmpty() && change.settings().isEmpty()) {
            return UsageLink.of(env, UsageLinkState.CONNECTED);
        }
        for (Edit edit : Stream.concat(change.script().stream(), change.settings().stream())
                .toList()) {
            if (edit.before().isPresent() && !Files.isRegularFile(edit.file().host(), LinkOption.NOFOLLOW_LINKS)) {
                return UsageLink.of(env, UsageLinkState.LINKED_FILE);
            }
        }
        if (!write) {
            return UsageLink.of(env, UsageLinkState.NOT_CONNECTED);
        }
        for (Edit edit : Stream.concat(change.script().stream(), change.settings().stream())
                .toList()) {
            if (edit.before().isEmpty()) {
                create(edit);
            } else {
                replace(query, edit);
            }
        }
        LOG.log(Level.INFO, "Claude 사용률을 연결했다: {0}", env);
        return new UsageLink(env, UsageLinkState.CONNECTED, true);
    }

    /** 있던 파일을 바꾸는 방법({@link #how}). */
    private enum Replace {
        /** 그 환경 안에서 권한 복사 + rename({@link ProviderQuery#replace()}). */
        INSIDE,
        /** 임시 파일에 원래 POSIX 권한을 입히고 원자적 바꿔치기. */
        POSIX,
        /** 원자적 바꿔치기만 — 권한이 없는 파일이거나 권한이 필요 없는 파일. */
        PLAIN
    }

    /** 고칠 파일 하나: 읽은 것(없던 파일이면 empty), 쓸 바이트, 있던 파일을 바꾸는 방법. */
    private record Edit(Location file, Optional<Text> before, byte[] after, Replace how) {
        static Edit created(Location file, byte[] after) {
            return new Edit(file, Optional.empty(), after, Replace.PLAIN);
        }
    }

    // 없던 파일 — 임시 파일에 쓰고 옮긴다. 그사이 생겼으면 덮지 않는다
    private void create(Edit edit) throws IOException {
        Path target = edit.file().host();
        Location temp = temp(edit.file(), edit.after());
        try {
            beforeReplace.run(target);
            Files.move(temp.host(), target);
        } catch (FileAlreadyExistsException e) {
            throw new Busy();
        } finally {
            Files.deleteIfExists(temp.host());
        }
    }

    // 있던 파일 — 다시 읽어 같을 때만 같은 폴더의 임시 파일로 원자적 바꿔치기. 원래 권한을 지킨다(클래스 설명)
    private void replace(ProviderQuery query, Edit edit) throws IOException {
        Path target = edit.file().host();
        unchanged(edit);
        Location temp = temp(edit.file(), edit.after());
        Optional<Location> original = Optional.empty();
        try {
            if (edit.how() == Replace.INSIDE) {
                // 비교도 그 환경 안에서 바꾸기 바로 앞에 한다 — 앱 쪽 비교와 바꾸기 사이에 명령 기동 시간이 끼지 않게(#399 재리뷰 N1)
                original = Optional.of(
                        temp(edit.file(), edit.before().orElseThrow().bytes()));
                beforeReplace.run(target);
                switch (query.replace()
                        .replace(edit.file().env(), temp.env(), original.get().env())) {
                    case REPLACED -> {}
                    case CHANGED -> throw new Busy();
                    case UNSUPPORTED -> throw new Unsupported();
                    case FAILED -> throw new IOException("그 환경 안에서 파일을 바꾸지 못했다");
                }
                return;
            }
            beforeReplace.run(target);
            unchanged(edit);
            if (edit.how() == Replace.POSIX) {
                Files.setPosixFilePermissions(
                        temp.host(), Files.getPosixFilePermissions(target, LinkOption.NOFOLLOW_LINKS));
            }
            move(temp.host(), target);
        } finally {
            Files.deleteIfExists(temp.host());
            if (original.isPresent()) {
                Files.deleteIfExists(original.get().host());
            }
        }
    }

    private static void move(Path temp, Path target) throws IOException {
        try {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void unchanged(Edit edit) throws IOException {
        byte[] now;
        try {
            now = Files.readAllBytes(edit.file().host());
        } catch (NoSuchFileException e) {
            throw new Busy();
        }
        if (!Arrays.equals(now, edit.before().orElseThrow().bytes())) {
            throw new Busy();
        }
    }

    // 같은 폴더의 임시 파일(두 이름). 쓰다 실패하면 반쯤 쓴 파일을 지운다
    private static Location temp(Location target, byte[] bytes) throws IOException {
        Location temp = target.sibling("." + target.name() + "." + UUID.randomUUID() + ".tanager.tmp")
                .orElseThrow(() -> new IOException("임시 파일 이름을 만들 수 없다"));
        try {
            Files.write(temp.host(), bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (FileAlreadyExistsException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(temp.host());
            throw e;
        }
        return temp;
    }

    /**
     * 읽은 파일. {@code text} 는 UTF-8(BOM 을 뗀 것)로 읽혔을 때만 있다.
     *
     * @param bom 앞에 UTF-8 BOM 이 있었나 — 고쳐 쓸 때 그대로 둔다
     * @param link 보통 파일이 아니다(링크 · Windows 에서 본 WSL 링크인 재분석 지점) — 읽지 않았다
     */
    private record Text(byte[] bytes, Optional<String> text, boolean bom, boolean link) {
        Text(byte[] bytes, Optional<String> text, boolean bom) {
            this(bytes, text, bom, false);
        }

        byte[] encode(String edited) {
            byte[] body = edited.getBytes(StandardCharsets.UTF_8);
            return bom ? concat(BOM, body) : body;
        }
    }

    // 없으면 empty. 보통 파일이 아니면(링크 — 가리키는 곳이 없어도) 읽지 않고 link. 너무 크거나 UTF-8 이 아니면 text 가 빈 Text.
    // "없음"은 없다고 확인될 때만이다 — Windows 에서 본 WSL 링크는 속성을 읽지 못해 exists 도 false 다(2026-12-05 실측)
    private static Optional<Text> read(Path file) throws IOException {
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.of(new Text(new byte[0], Optional.empty(), false, true));
        }
        if (Files.size(file) > MAX_BYTES) {
            return Optional.of(new Text(new byte[0], Optional.empty(), false));
        }
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (NoSuchFileException e) {
            // 읽는 사이 지워졌다
            throw new Busy();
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

    /** 그 환경 안에서 바꿀 도구가 없다 — 쓰지 않았다. */
    private static final class Unsupported extends IOException {
        private static final long serialVersionUID = 1L;
    }
}
