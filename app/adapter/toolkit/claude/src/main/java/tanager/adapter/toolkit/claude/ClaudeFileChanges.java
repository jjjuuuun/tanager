package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.out.ProviderQuery;
import tanager.domain.history.ConversationId;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ChangeSummary;
import tanager.domain.toolkit.ChangedFile;
import tanager.domain.toolkit.FileChange;
import tanager.domain.toolkit.FileText;
import tanager.domain.toolkit.TouchedFile;

/**
 * 대화가 고친 파일의 바뀐 내용(#374). 이전 내용은 Claude Code 의 되감기 스냅샷 {@code <사용자 폴더>/file-history/<대화 ID>/<이름>} 에서
 * 읽는다. 이름은 먼저 대화 기록의 {@code file-history-snapshot} 줄이 적은 판 1 의 {@code backupFileName} 을 쓰고({@link #firstBackups}, 목록을
 * 읽을 때 알려 준다), 없으면 {@code <해시>@v1} 로 찾는다 — 해시는 그 환경의 절대 경로 글자(도구 호출의 {@code file_path} 그대로)의 SHA-256 앞
 * 16자다. 형식은 공개 사양이 아니라 실제 폴더 · 대화 기록을 보고 정했다(2026-12-04).
 *
 * <ul>
 *   <li><b>이전</b> = 판 1: 그 대화가 파일 도구로 처음 손대기 직전 내용. 공식 문서는 체크포인트 100개를 넘어 지울 때도 파일마다 첫 스냅샷은 남긴다고
 *       한다. 판 1 이 없으면 새로 만든 파일은 빈 파일과 비교하고, 고친 파일은 비교할 이전 내용이 없다(서브에이전트만 고쳤거나 보관 기간이 지났다).
 *   <li><b>지금</b> = 디스크의 지금 파일. 마지막 판은 다음 말을 걸 때 만들어져 마지막 턴의 고침이 빠지기 때문이다. 대화 뒤에 사람 · 다른 대화가 고친
 *       것도 들어간다.
 * </ul>
 *
 * <p>읽기만 한다. 한쪽에서 {@link FileText#MAX_BYTES} + 1 바이트까지만 읽는다. 요약은 (스냅샷 · 지금 파일의 크기 · 시각)으로 캐시한다 — {@code
 * \\wsl.localhost} 를 거치면 읽기가 비싸다. 읽다 실패한 요약은 캐시하지 않는다. 내용은 결과로만 넘기고 남기지 않는다.
 */
final class ClaudeFileChanges {
    /** 들고 있을 요약 수(LRU). */
    static final int MAX_ENTRIES = 4096;

    /** 판 1 백업 이름을 들고 있을 대화 수(LRU). */
    static final int MAX_CONVERSATIONS = 256;

    private static final String HISTORY = "file-history";
    private static final String FIRST = "@v1";
    private static final int HASH_CHARS = 16;

    private record Key(ConversationId conversation, WorkspacePath path) {}

    private record Stamp(long size, FileTime modified) {}

    private record Entry(
            Optional<Path> backupFile, Optional<Stamp> backup, Optional<Stamp> now, ChangeSummary summary) {}

    /** 비교할 두 파일. */
    private record Sides(Optional<Path> backup, Optional<Path> now) {}

    private final FileOpener opener;
    private final Map<Key, Entry> summaries = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Entry> eldest) {
            return size() > MAX_ENTRIES;
        }
    };

    private final Map<ConversationId, Map<WorkspacePath, Optional<String>>> firstBackups =
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(
                        Map.Entry<ConversationId, Map<WorkspacePath, Optional<String>>> eldest) {
                    return size() > MAX_CONVERSATIONS;
                }
            };

    ClaudeFileChanges(FileOpener opener) {
        this.opener = Objects.requireNonNull(opener, "opener");
    }

    /** 대화 기록의 스냅샷 줄이 적은 판 1 백업 이름(비면 그때 파일이 없었다). 목록을 읽을 때 부른다. */
    synchronized void firstBackups(ConversationId conversation, Map<WorkspacePath, Optional<String>> backups) {
        firstBackups.put(conversation, Map.copyOf(backups));
    }

    FileChange change(ProviderQuery query, ChangedFile file) {
        try {
            Optional<Sides> sides = sides(query, file);
            return sides.isEmpty() ? new FileChange.NoSnapshot() : compare(sides.get());
        } catch (IOException e) {
            // 읽다 실패한 쪽을 "없다"로 보면 전부 지운 것처럼 보인다
            return new FileChange.NoSnapshot();
        } catch (RuntimeException e) {
            // 경로로 만들 수 없는 이름 등 — 파일 하나 때문에 대화의 다른 요약을 버리지 않는다(SPI: 예외 없음)
            return new FileChange.NoSnapshot();
        }
    }

    ChangeSummary summary(ProviderQuery query, ChangedFile file) {
        try {
            return counted(query, file);
        } catch (IOException e) {
            // 기억하지 않는다 — 다음 조회에서 다시 읽는다(잠깐 잠긴 파일 · 끊긴 \\wsl.localhost)
            return new FileChange.NoSnapshot().summary();
        } catch (RuntimeException e) {
            return new FileChange.NoSnapshot().summary();
        }
    }

    private ChangeSummary counted(ProviderQuery query, ChangedFile file) throws IOException {
        Optional<Sides> sides = sides(query, file);
        if (sides.isEmpty()) {
            return new FileChange.NoSnapshot().summary();
        }
        Key key = new Key(file.conversation(), file.file().file());
        Optional<Stamp> backup = sides.get().backup().flatMap(ClaudeFileChanges::stamp);
        Optional<Stamp> now = sides.get().now().flatMap(ClaudeFileChanges::stamp);
        Optional<Entry> known = known(key);
        if (known.isPresent()
                && known.get().backupFile().equals(sides.get().backup())
                && known.get().backup().equals(backup)
                && known.get().now().equals(now)) {
            return known.get().summary();
        }
        ChangeSummary summary = compare(sides.get()).summary();
        remember(key, new Entry(sides.get().backup(), backup, now, summary));
        return summary;
    }

    // 스냅샷이 있으면 그 판, 새로 만든 파일이면 빈 쪽. 어느 것도 아니면 비교할 수 없다
    private Optional<Sides> sides(ProviderQuery query, ChangedFile file) {
        Optional<Path> history = ClaudeFiles.locations(query)
                .userDir()
                .map(dir ->
                        dir.host().resolve(HISTORY).resolve(file.conversation().value()));
        if (history.isEmpty()) {
            return Optional.empty();
        }
        Optional<Path> now = query.host().apply(file.file().file());
        Optional<Optional<String>> recorded =
                recorded(file.conversation(), file.file().file());
        if (recorded.isPresent() && recorded.get().isEmpty()) {
            // 처음 손대기 전에는 없던 파일 — 빈 파일과 비교한다
            return Optional.of(new Sides(Optional.empty(), now));
        }
        Optional<Path> backup = recorded.flatMap(name -> name).flatMap(name -> inside(history.get(), name));
        for (String candidate : backup.isPresent()
                ? List.<String>of()
                : spellings(file.file().file().path())) {
            Path each = history.get().resolve(hash(candidate) + FIRST);
            if (Files.isRegularFile(each)) {
                backup = Optional.of(each);
                break;
            }
        }
        if (backup.isEmpty() && file.file().change() != TouchedFile.Change.CREATED) {
            return Optional.empty();
        }
        return Optional.of(new Sides(backup, now));
    }

    private synchronized Optional<Optional<String>> recorded(ConversationId conversation, WorkspacePath path) {
        return Optional.ofNullable(firstBackups.get(conversation)).map(backups -> backups.get(path));
    }

    // 기록이 적은 이름의 백업 파일. 스냅샷 폴더 안 파일 이름이 아니거나(밖 · 절대 경로 · 드라이브) 경로로 만들 수 없으면 empty — 해시 규칙으로 찾는다
    private static Optional<Path> inside(Path history, String name) {
        if (!plainName(name)) {
            return Optional.empty();
        }
        try {
            return Optional.of(history.resolve(name)).filter(Files::isRegularFile);
        } catch (InvalidPathException e) {
            return Optional.empty();
        }
    }

    // 기록이 적은 이름은 그 대화의 스냅샷 폴더 안 파일 이름이어야 한다 — 밖을 가리키면 쓰지 않는다
    private static boolean plainName(String name) {
        return !name.isEmpty()
                && !name.equals(".")
                && !name.equals("..")
                && name.chars().noneMatch(c -> c == '/' || c == '\\' || c == ':');
    }

    // 경로는 정규화돼 있다(드라이브 글자는 대문자). 기록이 소문자 드라이브로 썼을 수도 있다
    private static List<String> spellings(String path) {
        if (path.length() > 1 && path.charAt(1) == ':' && Character.isUpperCase(path.charAt(0))) {
            return List.of(path, Character.toLowerCase(path.charAt(0)) + path.substring(1));
        }
        return List.of(path);
    }

    private FileChange compare(Sides sides) throws IOException {
        Optional<byte[]> before =
                sides.backup().isPresent() ? Optional.of(read(sides.backup().get())) : Optional.empty();
        Optional<byte[]> after = sides.now().filter(Files::isRegularFile).isPresent()
                ? Optional.of(read(sides.now().get()))
                : Optional.empty();
        return FileChange.between(before, after);
    }

    private byte[] read(Path file) throws IOException {
        try (InputStream in = opener.open(file)) {
            return in.readNBytes(FileText.MAX_BYTES + 1);
        }
    }

    private static Optional<Stamp> stamp(Path file) {
        try {
            BasicFileAttributes attributes = Files.readAttributes(file, BasicFileAttributes.class);
            return attributes.isRegularFile()
                    ? Optional.of(new Stamp(attributes.size(), attributes.lastModifiedTime()))
                    : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    static String hash(String path) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(path.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, HASH_CHARS / 2);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 이 없는 JDK", e);
        }
    }

    private synchronized Optional<Entry> known(Key key) {
        return Optional.ofNullable(summaries.get(key));
    }

    private synchronized void remember(Key key, Entry entry) {
        summaries.put(key, entry);
    }
}
