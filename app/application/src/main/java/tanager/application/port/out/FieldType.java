package tanager.application.port.out;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.PathPattern;
import tanager.domain.toolkit.ProviderId;

/**
 * 설정 항목의 종류 = 설정 창의 컨트롤(#274, ADR-0006 개정 설정 창 S1). 범위 · 고를 값은 설정 읽기 규칙의 상수를 그대로 넣는다 — 화면과 읽기 규칙이
 * 어긋나지 않게. {@link #check} 는 쓰기 전에 보는 검사이고, 쓴 뒤의 판정은 설정을 다시 읽는 규칙(경고)이 한다.
 */
public sealed interface FieldType {

    /** 쓰기 전에 본 값의 문제. 없으면 비어 있다. */
    Optional<FieldProblem> check(JsonValue value);

    /** 고를 수 있는 값 하나와 화면 글자 키. */
    record Option(String value, String labelKey) {
        public Option {
            requireText(value, "value");
            requireText(labelKey, "labelKey");
        }
    }

    /** 켜고 끄기(토글). */
    record Bool() implements FieldType {
        @Override
        public Optional<FieldProblem> check(JsonValue value) {
            return value instanceof JsonValue.Bool ? Optional.empty() : Optional.of(FieldProblem.WRONG_TYPE);
        }
    }

    /** 하나 고르기 — 4개 이하면 분할 버튼, 넘으면 목록. 값은 파일에 쓰는 글자(열거는 대문자 이름)다. */
    record Choice(List<Option> options) implements FieldType {
        public Choice {
            options = List.copyOf(options);
        }

        @Override
        public Optional<FieldProblem> check(JsonValue value) {
            if (!(value instanceof JsonValue.Text(String text))) {
                return Optional.of(FieldProblem.WRONG_TYPE);
            }
            return isOption(options, text) ? Optional.empty() : Optional.of(FieldProblem.NOT_AN_OPTION);
        }
    }

    /** 여러 개 고르기(체크 상자들). 값은 고른 값의 배열(목록 순서)이다. */
    record Flags(List<Option> options) implements FieldType {
        public Flags {
            options = List.copyOf(options);
        }

        @Override
        public Optional<FieldProblem> check(JsonValue value) {
            if (!(value instanceof JsonValue.Array(List<JsonValue> items))) {
                return Optional.of(FieldProblem.WRONG_TYPE);
            }
            for (JsonValue item : items) {
                if (!(item instanceof JsonValue.Text(String text))) {
                    return Optional.of(FieldProblem.WRONG_TYPE);
                }
                if (!isOption(options, text)) {
                    return Optional.of(FieldProblem.NOT_AN_OPTION);
                }
            }
            return Optional.empty();
        }
    }

    /**
     * 정수(숫자 칸). 범위는 양 끝을 포함한다.
     *
     * @param unitKey 칸 뒤에 붙일 단위 글자 키
     */
    record Int(long min, long max, Optional<String> unitKey) implements FieldType {
        public Int {
            if (min > max) {
                throw new IllegalArgumentException("범위가 뒤집혔다: " + min + " > " + max);
            }
            Objects.requireNonNull(unitKey, "unitKey");
        }

        @Override
        public Optional<FieldProblem> check(JsonValue value) {
            if (!(value instanceof JsonValue.Int(long number))) {
                return Optional.of(FieldProblem.WRONG_TYPE);
            }
            return number < min || number > max ? Optional.of(FieldProblem.OUT_OF_RANGE) : Optional.empty();
        }
    }

    /** 실수(숫자 칸). 범위는 양 끝을 포함하고 {@code step} 은 칸의 한 칸 크기다. */
    record Decimal(double min, double max, double step, Optional<String> unitKey) implements FieldType {
        public Decimal {
            if (!(min <= max) || !(step > 0)) {
                throw new IllegalArgumentException("범위 · 간격이 틀렸다: " + min + " ~ " + max + " / " + step);
            }
            Objects.requireNonNull(unitKey, "unitKey");
        }

        @Override
        public Optional<FieldProblem> check(JsonValue value) {
            double number;
            if (value instanceof JsonValue.Real(double real)) {
                number = real;
            } else if (value instanceof JsonValue.Int(long integer)) {
                number = integer;
            } else {
                return Optional.of(FieldProblem.WRONG_TYPE);
            }
            return number < min || number > max ? Optional.of(FieldProblem.OUT_OF_RANGE) : Optional.empty();
        }
    }

    /** 글자 한 줄. */
    record Text() implements FieldType {
        @Override
        public Optional<FieldProblem> check(JsonValue value) {
            return nonBlank(value);
        }
    }

    /** 경로 하나(폴더 고르기 버튼이 붙는다). 그 환경의 경로인지는 설정을 읽는 규칙이 본다. */
    record Path() implements FieldType {
        @Override
        public Optional<FieldProblem> check(JsonValue value) {
            return nonBlank(value);
        }
    }

    /** 목록 원소의 종류. */
    enum Item {
        /** 절대 경로 glob — 이력 제외 규칙(SDD §9.3 {@code history.exclude}). */
        GLOB,
        /** 경로. */
        PATH,
        /** 공급자 id({@code [a-z0-9][a-z0-9-]{0,31}}). */
        ID
    }

    /** 글자 목록(한 줄에 하나). "Glob 목록"은 {@code TextList(GLOB)} 이다. */
    record TextList(Item item) implements FieldType {
        public TextList {
            Objects.requireNonNull(item, "item");
        }

        @Override
        public Optional<FieldProblem> check(JsonValue value) {
            if (!(value instanceof JsonValue.Array(List<JsonValue> items))) {
                return Optional.of(FieldProblem.WRONG_TYPE);
            }
            for (JsonValue element : items) {
                Optional<FieldProblem> problem = nonBlank(element).or(() -> itemProblem(element));
                if (problem.isPresent()) {
                    return problem;
                }
            }
            return Optional.empty();
        }

        private Optional<FieldProblem> itemProblem(JsonValue element) {
            String raw = ((JsonValue.Text) element).value();
            return switch (item) {
                case GLOB -> PathPattern.of(raw).isOk() ? Optional.empty() : Optional.of(FieldProblem.INVALID_GLOB);
                case PATH -> Optional.empty();
                case ID -> isProviderId(raw) ? Optional.empty() : Optional.of(FieldProblem.INVALID_ID);
            };
        }
    }

    /** 터미널 글꼴 이름(한글 글리프가 있는지 화면이 검사해 알린다). */
    record Font() implements FieldType {
        @Override
        public Optional<FieldProblem> check(JsonValue value) {
            return nonBlank(value);
        }
    }

    /** 그 테마에서 쓸 터미널 색 구성표 id(카드). */
    record ColorScheme(Theme theme) implements FieldType {
        public ColorScheme {
            Objects.requireNonNull(theme, "theme");
        }

        @Override
        public Optional<FieldProblem> check(JsonValue value) {
            if (!(value instanceof JsonValue.Text(String id))) {
                return Optional.of(FieldProblem.WRONG_TYPE);
            }
            return TerminalScheme.isId(id) ? Optional.empty() : Optional.of(FieldProblem.INVALID_ID);
        }
    }

    /**
     * 키 바로 가기(키 입력 칸 + 충돌 검사). 값은 {@code KeyStroke} 형식 원문(예 {@code "ctrl shift D"})이다. 키 원문의 해석 · 충돌 검사는 키 표를 아는
     * 화면이 한다(KeyConfig 와 같다).
     *
     * @param actionId 동작 id(SDD §8.2). prefix 키는 {@code keys.prefix}
     */
    record KeyBinding(String actionId) implements FieldType {
        public KeyBinding {
            requireText(actionId, "actionId");
        }

        @Override
        public Optional<FieldProblem> check(JsonValue value) {
            return nonBlank(value);
        }
    }

    /** 기본 셸 — 찾은 셸 목록에서 고른다(목록은 화면이 셸 탐지로 채운다). 값은 셸 id. */
    record Profile() implements FieldType {
        @Override
        public Optional<FieldProblem> check(JsonValue value) {
            return nonBlank(value);
        }
    }

    /** 셸 실행 파일(#328) — 지금 연결된 경로를 보이고, 비어 있으면 자동으로 찾는다. 파일이 있는지는 화면이 셸 실행 파일 포트로 따로 본다(블로킹). */
    record ShellExecutablePath(ShellTool tool) implements FieldType {
        public ShellExecutablePath {
            Objects.requireNonNull(tool, "tool");
        }

        @Override
        public Optional<FieldProblem> check(JsonValue value) {
            return nonBlank(value);
        }
    }

    /**
     * 셸별 표. 항목 key 는 {@code profiles} 이고 칸 하나가 {@code profiles.<셸 id>.<property>} 다. {@link #check} 는 칸 하나의 값을 본다.
     *
     * @param property 셸마다 고치는 키(예 {@code startDir})
     */
    record ProfileMap(String property) implements FieldType {
        public ProfileMap {
            requireText(property, "property");
        }

        @Override
        public Optional<FieldProblem> check(JsonValue value) {
            return nonBlank(value);
        }
    }

    private static boolean isOption(List<Option> options, String value) {
        for (Option option : options) {
            if (option.value().equals(value)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isProviderId(String raw) {
        try {
            new ProviderId(raw);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static Optional<FieldProblem> nonBlank(JsonValue value) {
        if (!(value instanceof JsonValue.Text(String text))) {
            return Optional.of(FieldProblem.WRONG_TYPE);
        }
        return text.isBlank() ? Optional.of(FieldProblem.BLANK) : Optional.empty();
    }

    private static void requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " 가 비어 있다");
        }
    }
}
