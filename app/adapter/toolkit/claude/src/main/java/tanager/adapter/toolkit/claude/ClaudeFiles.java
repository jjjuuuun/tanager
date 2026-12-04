package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import tanager.application.port.out.ProviderQuery;
import tanager.domain.history.ConversationId;
import tanager.domain.history.WorkspacePath;

/** Claude Code 폴더를 훑는 공통 도우미(#330). 못 읽는 폴더는 빈 것으로 본다. */
final class ClaudeFiles {
    private static final String JSONL = ".jsonl";
    /** Claude Code 는 폴더 이름이 이보다 길면 자르고 뒤에 해시를 붙인다. */
    static final int MAX_NAME = 200;

    private ClaudeFiles() {}

    /** 대화 기록 하나와 그 시각. */
    record Transcript(ConversationId id, Location file, Instant modified) {}

    static ClaudeLocations locations(ProviderQuery query) {
        return ClaudeLocations.resolve(
                query.env(), Optional.of(query.home()), query.variables(), query.paths(), query.host(), Files::exists);
    }

    /** 폴더 안의 것들(이름순). */
    static List<Location> children(Location dir, Predicate<Path> wanted) {
        List<Location> found = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir.host(), wanted::test)) {
            for (Path path : stream) {
                dir.child(path.getFileName().toString()).ifPresent(found::add);
            }
        } catch (IOException | DirectoryIteratorException e) {
            // 없거나 못 읽는 폴더
        }
        found.sort(Comparator.comparing(Location::name));
        return found;
    }

    /** 프로젝트 폴더 안의 대화 기록({@code <세션 ID>.jsonl}, 최근 것부터). */
    static List<Transcript> transcripts(Location projectDir) {
        List<Transcript> found = new ArrayList<>();
        for (Location file :
                children(projectDir, path -> path.getFileName().toString().endsWith(JSONL))) {
            String name = file.name();
            Optional<ConversationId> id = ConversationId.parse(name.substring(0, name.length() - JSONL.length()));
            Optional<Instant> modified = modified(file.host());
            if (id.isPresent() && modified.isPresent()) {
                found.add(new Transcript(id.get(), file, modified.get()));
            }
        }
        found.sort(Comparator.comparing(Transcript::modified).reversed());
        return found;
    }

    /**
     * 기록이 남아 있는 모든 대화의 ID({@code projects/<폴더>/<ID>.jsonl} 의 이름만 본다 — 파일을 열지도 속성을 묻지도 않는다). 어느 폴더라도 읽지 못하면 empty
     * — 빠진 이름을 "기록이 없다"로 잘못 알지 않게.
     */
    static Optional<Set<String>> conversations(ClaudeLocations locations) {
        Set<String> ids = new HashSet<>();
        if (locations.projectsDir().isEmpty()) {
            return Optional.of(ids);
        }
        try (DirectoryStream<Path> projects =
                Files.newDirectoryStream(locations.projectsDir().get().host(), Files::isDirectory)) {
            for (Path project : projects) {
                try (DirectoryStream<Path> files = Files.newDirectoryStream(project, "*" + JSONL)) {
                    for (Path file : files) {
                        String name = file.getFileName().toString();
                        ids.add(name.substring(0, name.length() - JSONL.length()));
                    }
                }
            }
        } catch (NoSuchFileException e) {
            // 대화한 적이 없다 — 또는 보는 사이 지워졌다
            return Files.exists(locations.projectsDir().get().host()) ? Optional.empty() : Optional.of(Set.of());
        } catch (IOException | DirectoryIteratorException e) {
            return Optional.empty();
        }
        return Optional.of(ids);
    }

    private static Optional<Instant> modified(Path file) {
        try {
            BasicFileAttributes attributes = Files.readAttributes(file, BasicFileAttributes.class);
            return attributes.isRegularFile()
                    ? Optional.of(attributes.lastModifiedTime().toInstant())
                    : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /** {@code folder} 의 프로젝트 폴더 후보들. 이름이 겹치는 다른 폴더의 것일 수 있어 기록마다 {@link #startedIn} 으로 확인한다. */
    static List<Location> projects(ClaudeLocations locations, WorkspacePath folder) {
        return locations
                .projectsDir()
                .map(dir -> children(dir, path -> names(path.getFileName().toString(), folder.path())))
                .orElse(List.of());
    }

    /** 기록의 첫 {@code cwd} 가 {@code folder} 인가 — 대화를 거기서 시작했다. */
    static boolean startedIn(WorkspacePath folder, Optional<String> cwd) {
        return cwd.flatMap(raw -> WorkspacePath.of(folder.env(), raw).value()).equals(Optional.of(folder));
    }

    /**
     * Claude Code 가 경로로 만드는 폴더 이름(자르기 전) — 영문 · 숫자 밖의 UTF-16 단위를 하나씩 {@code -} 로 바꾼다. Claude Code(JS, 정규식에
     * {@code u} 플래그 없음)처럼 서로게이트 쌍(이모지 등)은 {@code --} 가 된다 — Java 정규식은 코드 포인트 단위라 쓰지 않는다.
     */
    static String encoded(String path) {
        StringBuilder out = new StringBuilder(path.length());
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            boolean plain = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
            out.append(plain ? c : '-');
        }
        return out.toString();
    }

    /**
     * Claude Code 가 경로로 만드는 폴더 이름인가 — {@link #encoded} 를 앞 {@link #MAX_NAME} UTF-16 단위로 자른 것이다. 되돌릴 수는 없어 후보를 고르는 데만 쓰고,
     * 확인은 기록 안의 cwd 로 한다(ADR-0020). 드라이브 글자의 대소문자가 다른 폴더도 있어 대소문자를 가리지 않는다.
     */
    static boolean names(String folderName, String path) {
        String encoded = encoded(path).toLowerCase(Locale.ROOT);
        String actual = folderName.toLowerCase(Locale.ROOT);
        return encoded.length() <= MAX_NAME
                ? actual.equals(encoded)
                : actual.startsWith(encoded.substring(0, MAX_NAME));
    }
}
