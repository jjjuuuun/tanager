package tanager.adapter.toolkit.claude;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.Attribute;
import tanager.domain.toolkit.AttributeValue;
import tanager.domain.toolkit.SourceRef;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitScope;
import tanager.domain.toolkit.ToolkitWarning;

/**
 * 자동 메모리(#379) — Claude Code 가 스스로 쌓는 {@code <사용자 폴더>/projects/<프로젝트>/memory/} 의 {@code MEMORY.md}(목록, 세션 시작 때
 * 앞부분을 읽는다)와 항목 파일(필요할 때 읽는다). 문서 memory "Auto memory"(2026-12-04 확인): https://code.claude.com/docs/en/memory#auto-memory
 *
 * <p>프로젝트 뿌리는 {@link ProjectRoot}, 폴더 이름은 대화 기록 · 산출물과 같은 {@link ClaudeFiles#names} 로 찾는다(되돌릴 수 없는
 * 인코딩이라 이름이 겹치면 대소문자까지 같은 폴더를 먼저 본다). 사용자 폴더는 {@link ClaudeLocations} 가 정하므로 WSL 창은 그 배포판 홈 ·
 * {@code CLAUDE_CONFIG_DIR} 을 따른다. 기계마다의 개인 기록이라 범위는 {@link ToolkitScope#LOCAL} 이다.
 *
 * <p>내용은 이름 · 설명 · 종류 · 줄 수 · 첫 제목만 꺼낸다(본문은 도메인으로 넘기지 않는다). 읽기 전용이다.
 */
final class AutoMemoryReader implements ClaudeReader {

    static final String DIR = "memory";
    static final String INDEX = "MEMORY.md";
    private static final String EXTENSION = ".md";
    /** 항목 파일을 읽는 최대 수(이름순). {@code MEMORY.md} 는 따로 센다 — 문서가 목록을 200줄까지만 읽으므로 그 넘게 쓰일 일은 드물다. */
    static final int MAX_TOPICS = 200;

    /**
     * 파일마다 읽는 최대 바이트 — 앞머리({@link Frontmatter#MAX_BYTES})와 같다. 넘으면 줄 수를 {@code >N} 으로 보인다. 최악 {@code (1 +
     * MAX_TOPICS) × 64 KiB} 다. Claude Code 도 목록은 앞 25KB 만 읽는다.
     */
    static final int MAX_FILE_BYTES = 64 * 1024;

    /** {@code load} 속성 값 — 목록은 세션 시작 때, 항목 파일은 필요할 때 읽힌다. */
    static final String LOAD_INDEX = "index";

    static final String LOAD_ON_DEMAND = "onDemand";

    @Override
    public void read(ClaudeLayout layout, Collector out) {
        Optional<Location> projects = layout.projectsDir();
        if (projects.isEmpty()) {
            return;
        }
        String root = ProjectRoot.of(layout, out).path();
        Optional<Location> memory = memoryDir(projects.get(), root, out);
        if (memory.isEmpty()) {
            return;
        }
        List<Location> topics = new ArrayList<>();
        Optional<Location> index = Optional.empty();
        int total = 0;
        for (Location file : out.list(memory.get())) {
            String name = file.name();
            if (name.equals(INDEX)) {
                index = Optional.of(file);
            } else if (name.endsWith(EXTENSION) && !name.startsWith(".")) {
                total++;
                if (topics.size() < MAX_TOPICS) {
                    topics.add(file);
                }
            }
        }
        index.ifPresent(file -> note(out, file, true));
        for (Location file : topics) {
            note(out, file, false);
        }
        if (total > topics.size()) {
            out.warning(new ToolkitWarning.Truncated(new SourceRef(memory.get().env()), topics.size(), total));
        }
    }

    // 이름이 맞는 폴더 중 대소문자까지 같은 것 먼저, 그다음 이름순. memory 폴더가 있는 첫 것
    private static Optional<Location> memoryDir(Location projects, String root, Collector out) {
        String exact = ClaudeFiles.encoded(root);
        List<Location> candidates = new ArrayList<>();
        for (Location dir : out.list(projects)) {
            if (ClaudeFiles.names(dir.name(), root)) {
                candidates.add(dir);
            }
        }
        // 잘린 이름(뒤에 해시)은 되돌릴 수도 기록의 cwd 로 확인할 수도 없다 — 앞부분이 같은 폴더가 여럿이면 남의 메모리를 보이지 않게 고르지 않는다
        if (exact.length() > ClaudeFiles.MAX_NAME && candidates.size() > 1) {
            return Optional.empty();
        }
        candidates.sort(Comparator.comparing((Location dir) -> !dir.name().equals(exact)));
        for (Location dir : candidates) {
            Optional<Location> memory = dir.child(DIR);
            if (memory.isPresent()
                    && out.exists(memory.get().host())
                    && Files.isDirectory(memory.get().host())) {
                return memory;
            }
        }
        return Optional.empty();
    }

    private static void note(Collector out, Location file, boolean index) {
        out.read(file, Note::read).ifPresent(note -> {
            note.frontmatter().error().ifPresent(error -> out.malformed(file, error));
            Frontmatter fm = note.frontmatter().value().orElse(Frontmatter.EMPTY);
            List<Attribute> attributes = new ArrayList<>();
            if (!index) {
                fm.text("type", AttributeValue.Plain.MAX_CODE_POINTS)
                        .or(() -> fm.text("metadata.type", AttributeValue.Plain.MAX_CODE_POINTS))
                        .ifPresent(type -> attributes.add(ClaudeItems.plain("type", type)));
            }
            attributes.add(ClaudeItems.plain("load", index ? LOAD_INDEX : LOAD_ON_DEMAND));
            attributes.add(ClaudeItems.plain("lines", note.text().lines()));
            note.text().heading().ifPresent(heading -> attributes.add(ClaudeItems.plain("heading", heading)));
            String name = index ? INDEX : ClaudeItems.declaredName(fm, file.name());
            Optional<String> description =
                    index ? Optional.empty() : fm.text("description", ToolkitItem.MAX_DESCRIPTION_CODE_POINTS);
            out.item(
                    ClaudeItems.item(ToolkitKind.AUTO_MEMORY, ToolkitScope.LOCAL, name, description, file, attributes));
        });
    }

    /** 한 번 열어 읽은 앞머리와 본문 요약. */
    private record Note(Result<Frontmatter, FormatError> frontmatter, MarkdownText text) {
        static Note read(InputStream in) throws IOException {
            byte[] head = MarkdownText.head(in, MAX_FILE_BYTES);
            return new Note(Frontmatter.read(new ByteArrayInputStream(head)), MarkdownText.of(head, MAX_FILE_BYTES));
        }
    }
}
