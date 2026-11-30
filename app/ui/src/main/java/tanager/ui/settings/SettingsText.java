package tanager.ui.settings;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.Objects;
import java.util.Optional;
import java.util.ResourceBundle;
import tanager.application.port.in.SettingsRegistry;
import tanager.application.port.out.SettingsSection;

/**
 * 설정 창 섹션 · 항목의 화면 글자(#274). 앱의 섹션은 화면의 설정 글자 모음({@value #CORE}), 다른 모듈이 더한 섹션은 그 섹션이 알린 제 모음에서
 * 찾는다 — 모듈을 더할 때 화면 코드 · 번들을 고치지 않게. 언어는 화면 언어 규칙({@code Messages})과 같다: 한국어면 한국어, 그 밖은 영어. 없는 키는 키
 * 글자를 그대로 보인다(로그만 남긴다).
 */
public final class SettingsText implements SettingsRegistry.SettingsTexts {
    /** 앱 섹션의 글자 모음. */
    static final String CORE = "tanager.ui.i18n.settings";

    private static final System.Logger LOG = System.getLogger(SettingsText.class.getName());

    private final Locale locale;
    private final Map<String, Optional<ResourceBundle>> bundles = new HashMap<>();

    private SettingsText(Locale locale) {
        this.locale = locale;
    }

    /** {@code locale} 화면 언어의 글자. */
    public static SettingsText of(Locale locale) {
        Objects.requireNonNull(locale, "locale");
        return new SettingsText("ko".equals(locale.getLanguage()) ? Locale.KOREAN : Locale.ROOT);
    }

    @Override
    public String text(SettingsSection section, String key) {
        return text(section.texts().orElse(CORE), key);
    }

    /** 앱 설정 글자 모음의 글자. */
    String core(String key) {
        return text(CORE, key);
    }

    private String text(String bundle, String key) {
        Optional<ResourceBundle> found = bundles.computeIfAbsent(bundle, this::load);
        if (found.isPresent() && found.get().containsKey(key)) {
            return found.get().getString(key);
        }
        LOG.log(System.Logger.Level.DEBUG, "설정 글자가 없어 키를 보인다: {0} ({1})", key, bundle);
        return key;
    }

    private Optional<ResourceBundle> load(String bundle) {
        try {
            return Optional.of(ResourceBundle.getBundle(
                    bundle,
                    locale,
                    SettingsText.class.getClassLoader(),
                    ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES)));
        } catch (MissingResourceException e) {
            LOG.log(System.Logger.Level.WARNING, "설정 글자 모음이 없다: {0}", bundle);
            return Optional.empty();
        }
    }
}
