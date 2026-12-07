package tanager.ui.toolkit;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import tanager.domain.toolkit.Attribute;
import tanager.domain.toolkit.AttributeValue;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitOrigin;
import tanager.domain.toolkit.ToolkitScope;
import tanager.ui.i18n.Msg;

/**
 * 줄을 눌러 펼치는 상세의 글자(FR-TK-05 · FR-TK-07, ADR-0006 개정 #203). 순수 — 비밀값({@link AttributeValue.Masked})은 키만 보이고 값은
 * {@code ••••} 다(도메인이 원래 값을 갖지 않는다).
 *
 * @param title 스킬 · 커맨드는 {@code /이름}, 그 밖은 이름
 * @param description 설명(있으면)
 * @param scope 범위 전체 이름. 계정 · 플러그인 출처면 그 출처가 붙는다(#389)
 * @param source 원본 파일(그 환경의 경로)
 * @param shadowedBy 가려졌으면 무엇이 앞서는지(가린 항목의 범위 · 원본, 없으면 관리형 설정이 막는다는 말)
 * @param attributes 속성(화면 언어의 이름표 · 보일 값, 원래 순서)
 * @param maskedNote 가린 값이 있으면 그 안내
 * @param modified 원본의 수정 날짜(지난 읽기가 적어 둔 시각을 알 때)
 * @param typeable 터미널에 {@code /이름} 을 입력할 수 있는 종류인가(스킬 · 커맨드)
 */
public record ToolkitDetail(
        String title,
        Optional<String> description,
        String scope,
        String source,
        Optional<String> shadowedBy,
        List<Line> attributes,
        Optional<String> maskedNote,
        Optional<String> modified,
        boolean typeable) {

    /** 속성 한 줄. */
    public record Line(String key, String value) {
        public Line {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(value, "value");
        }
    }

    public ToolkitDetail {
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(shadowedBy, "shadowedBy");
        attributes = List.copyOf(attributes);
        Objects.requireNonNull(maskedNote, "maskedNote");
        Objects.requireNonNull(modified, "modified");
    }

    /**
     * @param winner 가린 항목({@code QueryToolkitUseCase#winnerOf})
     * @param modified 원본의 수정 시각({@code QueryToolkitUseCase#modified})
     */
    public static ToolkitDetail of(
            ToolkitItem item, Optional<ToolkitItem> winner, Optional<Instant> modified, Instant now, ZoneId zone) {
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(winner, "winner");
        boolean typeable = typeable(item.kind());
        List<Line> lines = new ArrayList<>();
        boolean masked = false;
        for (Attribute attribute : item.attributes()) {
            String value = switch (attribute.value()) {
                case AttributeValue.Plain(String text) -> ToolkitLabels.value(attribute.key(), text);
                case AttributeValue.Masked _ -> Msg.TOOLKIT_MASKED.text();
            };
            masked |= attribute.value() instanceof AttributeValue.Masked;
            lines.add(new Line(ToolkitLabels.key(attribute.key()), value));
        }
        Optional<String> shadowedBy = item.shadowed()
                ? Optional.of(winner.map(w -> Msg.TOOLKIT_DETAIL_SHADOWED_BY.text(
                                scope(w.scope()), shown(w.source().file().path())))
                        .orElseGet(Msg.TOOLKIT_DETAIL_SHADOWED_POLICY::text))
                : Optional.empty();
        return new ToolkitDetail(
                typeable ? "/" + item.name() : item.name(),
                item.description(),
                scope(item),
                shown(item.source().file().path()),
                shadowedBy,
                lines,
                masked ? Optional.of(Msg.TOOLKIT_MASKED_NOTE.text()) : Optional.empty(),
                modified.map(at -> ToolkitDates.format(at, now, zone)),
                typeable);
    }

    /** 화면에서 줄인 자리. */
    static final String ELLIPSIS = "…";

    /** 계정 동기화 폴더 이름 — 조직 UUID {@code _} 계정 UUID(#389). */
    private static final Pattern ACCOUNT_BUCKET =
            Pattern.compile("(?i)(?<=[/\\\\])[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
                    + "_[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}(?=[/\\\\])");

    /**
     * 상세에 보일 원본 경로 — 계정 버킷 폴더 이름(계정 식별자)을 {@link #ELLIPSIS} 로 줄인다. 보이기만 줄이고 열기 · 경로 복사는 항목의 실제 경로를 쓴다
     * ({@code ToolkitCommands}).
     */
    static String shown(String path) {
        return ACCOUNT_BUCKET.matcher(path).replaceAll(ELLIPSIS);
    }

    /** 터미널에 {@code /이름} 으로 부를 수 있는 종류. */
    static boolean typeable(ToolkitKind kind) {
        return kind == ToolkitKind.SKILL || kind == ToolkitKind.COMMAND;
    }

    /** 범위 전체 이름과 (계정 · 플러그인이면) 출처. */
    static String scope(ToolkitItem item) {
        String scope = scope(item.scope());
        return switch (item.origin()) {
            case ToolkitOrigin.Config _ -> scope;
            case ToolkitOrigin.Account _ -> Msg.TOOLKIT_ORIGIN_ACCOUNT.text(scope);
            case ToolkitOrigin.Plugin(String id, boolean enabled) ->
                (enabled ? Msg.TOOLKIT_ORIGIN_PLUGIN : Msg.TOOLKIT_ORIGIN_PLUGIN_OFF).text(scope, id);
        };
    }

    /** 범위 전체 이름. */
    static String scope(ToolkitScope scope) {
        return switch (scope) {
            case PROJECT -> Msg.TOOLKIT_SCOPE_PROJECT.text();
            case USER -> Msg.TOOLKIT_SCOPE_USER.text();
            case LOCAL -> Msg.TOOLKIT_SCOPE_LOCAL.text();
            case PARENT -> Msg.TOOLKIT_SCOPE_PARENT.text();
            case MANAGED -> Msg.TOOLKIT_SCOPE_MANAGED.text();
        };
    }
}
