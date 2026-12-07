package tanager.ui.sidebar;

import java.time.Duration;
import java.util.Objects;
import tanager.ui.i18n.Messages;
import tanager.ui.i18n.Msg;

/** 일 줄 오른쪽의 짧은 경과 시간(#378): 1분 전에는 초, 1시간 전에는 분, 그 뒤는 시간 · 분. 순수. */
final class TaskElapsed {
    private TaskElapsed() {}

    /** {@code elapsed} 를 {@code messages} 의 말로. 음수는 0 으로 본다. */
    static String compact(Duration elapsed, Messages messages) {
        Objects.requireNonNull(elapsed, "elapsed");
        Objects.requireNonNull(messages, "messages");
        long seconds = Math.max(0, elapsed.toSeconds());
        if (seconds < 60) {
            return messages.text(Msg.SIDEBAR_TASK_ELAPSED_SECONDS, seconds);
        }
        long minutes = seconds / 60;
        if (minutes < 60) {
            return messages.text(Msg.SIDEBAR_TASK_ELAPSED_MINUTES, minutes);
        }
        return messages.text(Msg.SIDEBAR_TASK_ELAPSED_HOURS, minutes / 60, minutes % 60);
    }
}
