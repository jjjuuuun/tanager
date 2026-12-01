package tanager.ui.settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.FieldType;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.KeyConfig;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsSection;
import tanager.application.port.out.SettingsValues;
import tanager.domain.session.ProfileId;

/**
 * 설정 창 안의 값(#310, 사용자 결정 2026-12-01 "저장을 눌러야 반영"): 마지막으로 읽은 설정({@code saved}) 위에 저장하지 않은 변경({@code pending},
 * 키 경로 → 값, 비면 키를 지워 기본값으로)을 얹는다. 저장할 때 {@code pending} 을 한 번에 쓴다. 불변 값 — 바꾸는 메서드는 새 값을 돌려준다.
 *
 * <p>저장한 값과 같아지는 변경은 담지 않는다(되돌리면 "저장하지 않은 변경" 에서 빠진다). 키는 항목 키이거나 셸별 표의 칸({@code profiles.<id>.<속성>})이다.
 */
record SettingsDraft(AppConfig saved, Map<ConfigPath, Optional<JsonValue>> pending) {
    private static final String PROFILES = "profiles";
    private static final ConfigPath PROFILE_TABLE = ConfigPath.of(PROFILES);
    private static final ConfigPath PREFIX = ConfigPath.of("keys", "prefix");

    SettingsDraft {
        Objects.requireNonNull(saved, "saved");
        pending = Collections.unmodifiableMap(new TreeMap<>(pending));
    }

    /** 저장하지 않은 변경이 없는 창 안 값. */
    static SettingsDraft of(AppConfig saved) {
        return new SettingsDraft(saved, Map.of());
    }

    boolean isEmpty() {
        return pending.isEmpty();
    }

    /** 저장하지 않은 변경 수(키 수). */
    int count() {
        return pending.size();
    }

    /** {@code key} 의 창 안 값. 정하지 않은 값이면 비어 있다({@link SettingsValues#valueOf} 와 같은 뜻). */
    Optional<JsonValue> valueOf(ConfigPath key) {
        Objects.requireNonNull(key, "key");
        if (pending.containsKey(key)) {
            return effective(key, pending.get(key));
        }
        if (key.equals(PROFILE_TABLE)) {
            return profileTable();
        }
        return SettingsValues.valueOf(saved, key);
    }

    /** 셸별 표의 셸 id 들: 저장한 것 다음에 창 안에서 새로 적은 것. */
    Set<String> profileIds() {
        Set<String> ids = new LinkedHashSet<>();
        for (ProfileId id : saved.profiles().keySet()) {
            ids.add(id.value());
        }
        for (ConfigPath key : pending.keySet()) {
            if (isCell(key)) {
                ids.add(key.keys().get(1));
            }
        }
        return ids;
    }

    /** 창 안 값의 키 설정 — 저장하지 않은 바인딩과도 충돌을 검사하게. */
    KeyConfig keys() {
        Optional<String> prefix = text(valueOf(PREFIX)).filter(raw -> !raw.isBlank());
        Map<String, String> bindings = new LinkedHashMap<>(saved.keys().bindings());
        for (Map.Entry<ConfigPath, Optional<JsonValue>> entry : pending.entrySet()) {
            List<String> keys = entry.getKey().keys();
            if (keys.size() == 3 && keys.get(0).equals("keys") && keys.get(1).equals("bindings")) {
                Optional<String> raw = text(entry.getValue()).filter(value -> !value.isBlank());
                if (raw.isPresent()) {
                    bindings.put(keys.get(2), raw.get());
                } else {
                    bindings.remove(keys.get(2));
                }
            }
        }
        return new KeyConfig(prefix, bindings);
    }

    /** 값을 바꾼다. 저장한 값과 같아지면 그 키는 변경에서 빠진다. */
    SettingsDraft edit(Map<ConfigPath, Optional<JsonValue>> changes) {
        Map<ConfigPath, Optional<JsonValue>> next = new TreeMap<>(pending);
        for (Map.Entry<ConfigPath, Optional<JsonValue>> change : changes.entrySet()) {
            ConfigPath key = change.getKey();
            if (effective(key, change.getValue()).equals(SettingsValues.valueOf(saved, key))) {
                next.remove(key);
            } else {
                next.put(key, change.getValue());
            }
        }
        return new SettingsDraft(saved, next);
    }

    /** 설정을 다시 읽었다: 변경이 없는 키는 새 값을 보이고, 변경은 남긴다(저장 때 덮어쓴다). 새 값과 같아진 변경은 빠진다. */
    SettingsDraft rebase(AppConfig next) {
        return new SettingsDraft(next, Map.of()).edit(pending);
    }

    /** 저장이 끝났다: 보낸 변경은 빼고(읽기 규칙으로 정리된 값이라도) 그 사이 새로 바꾼 값만 남긴다. */
    SettingsDraft afterSave(Map<ConfigPath, Optional<JsonValue>> sent, AppConfig next) {
        Map<ConfigPath, Optional<JsonValue>> left = new TreeMap<>(pending);
        for (Map.Entry<ConfigPath, Optional<JsonValue>> entry : sent.entrySet()) {
            if (entry.getValue().equals(left.get(entry.getKey()))) {
                left.remove(entry.getKey());
            }
        }
        return new SettingsDraft(next, Map.of()).edit(left);
    }

    /** 변경을 모두 버린다. */
    SettingsDraft discard() {
        return of(saved);
    }

    /** 이 항목에 저장하지 않은 변경이 있는가(셸별 표는 그 속성의 칸 어디든). */
    boolean pendingFor(SettingField field) {
        if (pending.containsKey(field.key())) {
            return true;
        }
        if (field.type() instanceof FieldType.ProfileMap(String property)) {
            for (ConfigPath key : pending.keySet()) {
                if (isCell(key) && key.keys().get(2).equals(property)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 창 안 값이 기본값과 다른가 — "↺ 변경됨". */
    boolean changed(SettingField field) {
        return !valueOf(field.key()).equals(field.defaultValue());
    }

    /** 항목 하나의 "↺ 변경됨" 이 지울 키들(창 안 값 기준). 셸별 표는 값이 있는 칸마다다. */
    List<ConfigPath> resetKeys(SettingField field) {
        if (!changed(field)) {
            return List.of();
        }
        if (field.type() instanceof FieldType.ProfileMap(String property)) {
            List<ConfigPath> keys = new ArrayList<>();
            for (String id : new TreeSet<>(profileIds())) {
                ConfigPath cell = ConfigPath.of(PROFILES, id, property);
                if (valueOf(cell).isPresent()) {
                    keys.add(cell);
                }
            }
            return keys;
        }
        return List.of(field.key());
    }

    /** 섹션 "기본값으로 되돌리기" 가 지울 키들(창 안 값 기준, 키 경로 순서). */
    Map<ConfigPath, Optional<JsonValue>> resetChanges(SettingsSection section) {
        Map<ConfigPath, Optional<JsonValue>> changes = new TreeMap<>();
        for (SettingField field : section.fields()) {
            for (ConfigPath key : resetKeys(field)) {
                changes.put(key, Optional.empty());
            }
        }
        return changes;
    }

    // 키를 지우는 변경은 기본값(기본 설정에서의 값)이다 — 없을 수 있는 키는 비어 있다
    private static Optional<JsonValue> effective(ConfigPath key, Optional<JsonValue> value) {
        return value.isPresent() ? value : SettingsValues.valueOf(AppConfig.defaults(), key);
    }

    private static boolean isCell(ConfigPath key) {
        return key.keys().size() == 3 && key.keys().getFirst().equals(PROFILES);
    }

    // 저장한 표 위에 바꾼 칸을 얹는다. 셸 id 순서
    private Optional<JsonValue> profileTable() {
        Map<String, Map<String, JsonValue>> rows = new TreeMap<>();
        if (SettingsValues.valueOf(saved, PROFILE_TABLE).orElse(null) instanceof JsonValue.Obj table) {
            for (Map.Entry<String, JsonValue> row : table.fields().entrySet()) {
                if (row.getValue() instanceof JsonValue.Obj cells) {
                    rows.put(row.getKey(), new LinkedHashMap<>(cells.fields()));
                }
            }
        }
        for (Map.Entry<ConfigPath, Optional<JsonValue>> entry : pending.entrySet()) {
            if (!isCell(entry.getKey())) {
                continue;
            }
            String id = entry.getKey().keys().get(1);
            String property = entry.getKey().keys().get(2);
            Map<String, JsonValue> row = rows.computeIfAbsent(id, unused -> new LinkedHashMap<>());
            entry.getValue().ifPresentOrElse(value -> row.put(property, value), () -> row.remove(property));
        }
        Map<String, JsonValue> table = new LinkedHashMap<>();
        rows.forEach((id, cells) -> {
            if (!cells.isEmpty()) {
                table.put(id, new JsonValue.Obj(cells));
            }
        });
        return table.isEmpty() ? Optional.empty() : Optional.of(new JsonValue.Obj(table));
    }

    private static Optional<String> text(Optional<JsonValue> value) {
        return value.filter(JsonValue.Text.class::isInstance).map(v -> ((JsonValue.Text) v).value());
    }
}
