package tanager.application.port.out;

import java.util.Objects;

/** 터미널 색 구성표를 가져오지 못한 이유(#274). 화면이 사용자 말로 바꿔 보인다. */
public sealed interface SchemeImportError {

    /** 로그용 한 줄 설명. */
    String describe();

    /** 파일을 읽지 못했다. */
    record Unreadable(String detail) implements SchemeImportError {
        public Unreadable {
            Objects.requireNonNull(detail, "detail");
        }

        @Override
        public String describe() {
            return "구성표 파일을 읽지 못했다: " + detail;
        }
    }

    /** 파일이 너무 크다 — 구성표 파일로 보기 어렵다. */
    record TooLarge(long bytes) implements SchemeImportError {
        @Override
        public String describe() {
            return "구성표 파일이 너무 크다: " + bytes + " 바이트";
        }
    }

    /** 형식이 틀렸다. {@code detail} 은 틀린 자리(예 {@code ansi[3]}). */
    record Invalid(Problem problem, String detail) implements SchemeImportError {
        public Invalid {
            Objects.requireNonNull(problem, "problem");
            Objects.requireNonNull(detail, "detail");
        }

        @Override
        public String describe() {
            return "구성표 형식이 틀렸다(" + problem + "): " + detail;
        }
    }

    /** 앱에 들어 있는 구성표와 같은 id 다 — 덮지 않는다. */
    record Reserved(String id) implements SchemeImportError {
        public Reserved {
            Objects.requireNonNull(id, "id");
        }

        @Override
        public String describe() {
            return "기본 구성표와 같은 id 라 가져오지 않았다: " + id;
        }
    }

    /** 사용자 폴더에 쓰지 못했다. */
    record WriteFailed(String detail) implements SchemeImportError {
        public WriteFailed {
            Objects.requireNonNull(detail, "detail");
        }

        @Override
        public String describe() {
            return "구성표를 저장하지 못했다: " + detail;
        }
    }

    /** 형식 문제. */
    enum Problem {
        /** JSON 문법이 틀렸다(UTF-8 아님 포함). */
        NOT_JSON,
        /** 맨 바깥이 객체가 아니다. */
        NOT_OBJECT,
        /** 이름({@code name})이 없거나 비었다. */
        MISSING_NAME,
        /** 종류({@code kind})가 {@code dark} · {@code light} 가 아니다. */
        BAD_KIND,
        /** 색이 {@code #RRGGBB} 가 아니다. */
        BAD_COLOR,
        /** ANSI 색({@code ansi})이 16개 배열이 아니다. */
        ANSI_COUNT,
        /** 파일 이름 · id 로 구성표 id 를 만들 수 없다. */
        BAD_ID
    }
}
