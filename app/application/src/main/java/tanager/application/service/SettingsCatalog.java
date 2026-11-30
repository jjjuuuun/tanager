package tanager.application.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tanager.application.port.in.SettingsRegistry;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsContributor;
import tanager.application.port.out.SettingsSection;

/**
 * 기여자들의 섹션을 모은 설정 레지스트리(#274). 만들 때 한 번 모으고 그 뒤로는 바뀌지 않는다. 같은 id 의 섹션 · 같은 키의 항목은 먼저 온 것만 남긴다 —
 * 두 모듈이 한 키를 다르게 그리면 화면과 JSON 이 어긋나서다. 예외를 던지는 기여자는 빼고 로그만 남긴다(앱이 뜨지 않으면 안 된다).
 */
public final class SettingsCatalog implements SettingsRegistry {
    private static final System.Logger LOG = System.getLogger(SettingsCatalog.class.getName());
    private static final Comparator<SettingsSection> ORDER =
            Comparator.comparingInt(SettingsSection::order).thenComparing(SettingsSection::id);

    private final List<SettingsSection> sections;

    public SettingsCatalog(List<SettingsContributor> contributors) {
        this.sections = collect(List.copyOf(contributors));
    }

    private static List<SettingsSection> collect(List<SettingsContributor> contributors) {
        Set<String> ids = new HashSet<>();
        Set<ConfigPath> keys = new HashSet<>();
        List<SettingsSection> collected = new ArrayList<>();
        for (SettingsContributor contributor : contributors) {
            for (SettingsSection section : contributed(contributor)) {
                if (!ids.add(section.id())) {
                    LOG.log(System.Logger.Level.WARNING, "설정 섹션 id 가 겹쳐 뺀다: {0} ({1})", section.id(), section.source());
                    continue;
                }
                List<SettingField> fields = new ArrayList<>();
                for (SettingField field : section.fields()) {
                    if (keys.add(field.key())) {
                        fields.add(field);
                    } else {
                        LOG.log(System.Logger.Level.WARNING, "설정 키가 겹쳐 뺀다: {0} ({1})", field.id(), section.source());
                    }
                }
                collected.add(section.withFields(fields));
            }
        }
        collected.sort(ORDER);
        return List.copyOf(collected);
    }

    private static List<SettingsSection> contributed(SettingsContributor contributor) {
        try {
            return List.copyOf(contributor.sections());
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "설정 섹션을 만들지 못한 기여자를 뺀다: " + contributor.getClass(), e);
            return List.of();
        }
    }

    @Override
    public List<SettingsSection> sections() {
        return sections;
    }

    @Override
    public Optional<SettingField> field(ConfigPath key) {
        Objects.requireNonNull(key, "key");
        for (SettingsSection section : sections) {
            for (SettingField field : section.fields()) {
                if (field.key().equals(key)) {
                    return Optional.of(field);
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public List<SectionMatch> search(String query, SettingsTexts texts) {
        Objects.requireNonNull(texts, "texts");
        String wanted = fold(Objects.requireNonNull(query, "query").strip());
        List<SectionMatch> matches = new ArrayList<>();
        for (SettingsSection section : sections) {
            matchOf(section, wanted, texts).ifPresent(matches::add);
        }
        return matches;
    }

    private static Optional<SectionMatch> matchOf(SettingsSection section, String wanted, SettingsTexts texts) {
        List<TextRange> titleHits = hits(texts.text(section, section.titleKey()), wanted);
        boolean all = wanted.isEmpty() || !titleHits.isEmpty();
        List<FieldMatch> fields = new ArrayList<>();
        for (SettingField field : section.fields()) {
            List<TextRange> labelHits = hits(texts.text(section, field.labelKey()), wanted);
            if (all || !labelHits.isEmpty() || otherwiseFound(section, field, wanted, texts)) {
                fields.add(new FieldMatch(field, labelHits));
            }
        }
        return fields.isEmpty() ? Optional.empty() : Optional.of(new SectionMatch(section, titleHits, fields));
    }

    private static boolean otherwiseFound(
            SettingsSection section, SettingField field, String wanted, SettingsTexts texts) {
        if (fold(texts.text(section, field.helpKey())).contains(wanted)
                || fold(field.id()).contains(wanted)) {
            return true;
        }
        for (String alias : field.aliases()) {
            if (fold(alias).contains(wanted)) {
                return true;
            }
        }
        return false;
    }

    // 글자 수가 바뀌지 않는 접기만 쓴다 — 범위가 원래 글자에 그대로 맞게(ROOT 소문자는 한글 · 라틴 기본 글자의 길이를 바꾸지 않는다)
    private static List<TextRange> hits(String text, String wanted) {
        if (wanted.isEmpty()) {
            return List.of();
        }
        String folded = fold(text);
        if (folded.length() != text.length()) {
            return List.of();
        }
        List<TextRange> ranges = new ArrayList<>();
        int from = folded.indexOf(wanted);
        while (from >= 0) {
            ranges.add(new TextRange(from, from + wanted.length()));
            from = folded.indexOf(wanted, from + wanted.length());
        }
        return ranges;
    }

    private static String fold(String text) {
        return text.toLowerCase(Locale.ROOT);
    }
}
