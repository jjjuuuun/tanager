package tanager.ui.notice;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 알림 문장 속 첫 절대 경로(#391, 순수). 알림은 하위 계층이 만든 문장으로 오므로 경로를 따로 받지 못한 경우 문장에서 찾는다. 공백 · 따옴표 · 괄호에서
 * 끝나고 끝의 문장 부호는 뺀다. 공백이 든 경로는 공백 앞까지만 찾는다 — 경로를 아는 쪽은 직접 넘긴다.
 */
final class NoticePaths {
    // 앞이 문장 처음 · 공백 · 여는 괄호 · 따옴표일 때만: C:\ · C:/ · \\서버 · /폴더
    private static final Pattern PATH =
            Pattern.compile("(?<![^\\s(\"'])(?:[A-Za-z]:[\\\\/]|\\\\\\\\(?=[^\\s\\\\])|/(?=[^\\s/]))[^\\s\"'()<>|]*");
    private static final Pattern TRAILING = Pattern.compile("[.,;:]+$");

    private NoticePaths() {}

    static Optional<String> find(String text) {
        Matcher matcher = PATH.matcher(text);
        if (!matcher.find()) {
            return Optional.empty();
        }
        return Optional.of(TRAILING.matcher(matcher.group()).replaceFirst(""));
    }
}
