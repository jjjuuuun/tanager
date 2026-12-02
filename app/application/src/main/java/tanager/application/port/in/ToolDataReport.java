package tanager.application.port.in;

import java.util.List;
import java.util.Objects;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.ToolDataPart;

/**
 * 지금까지 잰 AI 도구 데이터(FR-TK-13, #330).
 *
 * @param entries 찾은 순서
 * @param complete 다 읽었는가
 */
public record ToolDataReport(List<Entry> entries, boolean complete) {

    /** 그 환경의 홈에 있는 것. */
    public record Entry(ShellEnvironment env, ToolDataPart part) {
        public Entry {
            Objects.requireNonNull(env, "env");
            Objects.requireNonNull(part, "part");
        }
    }

    public ToolDataReport {
        entries = List.copyOf(entries);
    }
}
