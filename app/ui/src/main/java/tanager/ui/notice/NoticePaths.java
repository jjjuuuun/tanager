package tanager.ui.notice;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 알림 문장 속 첫 절대 경로(#391, 순수). 알림은 하위 계층이 만든 문장으로 오므로 경로를 따로 받지 못한 경우 문장에서 찾는다. 공백 · 따옴표 · 괄호에서
 * 끝나고 끝의 문장 부호는 뺀다. 공백 뒤로 경로 조각(구분자가 든 낱말)이나 한글이 아닌 낱말({@code My Docs} 의 {@code Docs})이 이어지면 공백 든
 * 경로일 수 있어 어디서 끝나는지 알 수 없으니 찾지 않는다 — 틀린 경로를 복사하느니 복사 단추를 숨긴다. 한국어 조사 · 낱말({@code 에} · {@code 폴더가})
 * 이나 문장 끝은 경로의 끝으로 본다. 경로를 아는 쪽은 직접 넘긴다.
 *
 * <p>{@code /} 로 시작하는 것은 폴더가 둘 이상일 때만 경로로 본다 — 슬래시 명령({@code /review}) · 설정 안내 문장의 홀로 선 {@code /} 를
 * 경로로 잡지 않으려는 것이다. 드라이브는 루트 뒤에 글자가 있어야 한다.
 */
final class NoticePaths {
    // 앞이 문장 처음 · 공백 · 여는 괄호 · 따옴표 · 콜론일 때만: C:\ · C:/ · \\서버 · /폴더
    private static final Pattern PATH =
            Pattern.compile("(?<![^\\s(\"'\u201C\u2018\u300C:])(?:[A-Za-z]:[\\\\/]|\\\\\\\\(?=[^\\s\\\\])|/(?=[^\\s/]))"
                    + "[^\\s\"'()<>|\u201D\u2019\u300D]*");
    private static final Pattern DRIVE = Pattern.compile("[A-Za-z]:[\\\\/]");
    private static final Pattern TRAILING = Pattern.compile("[.,;:]+$");
    // 공백 뒤 다음 낱말에 경로 구분자가 있거나 한글이 아닌 글자 · 숫자로 시작한다 — 앞의 경로가 공백에서 끊겼을 수 있다
    private static final Pattern CONTINUES = Pattern.compile("\\s+(?:[^\\s]*[\\\\/]|[\\p{L}\\p{N}&&[^\\p{IsHangul}]])");

    private NoticePaths() {}

    static Optional<String> find(String text) {
        Matcher matcher = PATH.matcher(text);
        while (matcher.find()) {
            String found = TRAILING.matcher(matcher.group()).replaceFirst("");
            if (plausible(found)) {
                boolean cut = CONTINUES
                        .matcher(text)
                        .region(matcher.end(), text.length())
                        .lookingAt();
                return cut ? Optional.empty() : Optional.of(found);
            }
        }
        return Optional.empty();
    }

    private static boolean plausible(String path) {
        if (path.startsWith("\\\\")) {
            return path.length() > 2;
        }
        if (DRIVE.matcher(path).lookingAt()) {
            return path.length() > 3;
        }
        // /폴더/… — 첫 / 뒤에 빈 칸이 아닌 폴더가 하나 더 있다
        int second = path.indexOf('/', 1);
        return second > 1 && second < path.length() - 1;
    }
}
