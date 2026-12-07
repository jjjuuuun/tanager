package tanager.ui.sidebar;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.RunningTask;
import tanager.ui.html.Html;
import tanager.ui.i18n.Msg;

/**
 * 실행 중인 대화 줄 바로 뒤에 놓을 일 줄들(#378). 대화 줄의 자식이 아니라 같은 단계의 형제로 둔다 — 폴더를 펴면 늘 보이고 펼침 상태를 따로 기억할 것이
 * 없다(들여쓰기는 {@link TaskLine} 이 그린다). 앞의 {@link #SHOWN} 개만 보이고 나머지는 "그 밖에 N개" 한 줄로 접는다. 읽기 전용이라 메뉴 · 열기
 * 대상이 없다. EDT 에서 부른다(툴팁 폭을 글꼴로 잰다).
 */
final class TaskRows {
    /** 대화 하나 아래에 보일 가장 많은 일 줄. */
    static final int SHOWN = 5;

    private TaskRows() {}

    /** 대화 {@code conversation} 이 돌리는 {@code tasks}(보일 순서)의 줄들. 없으면 줄도 없다. */
    static List<SidebarItem> of(ConversationRef conversation, List<RunningTask> tasks, ZoneId zone, Locale locale) {
        Objects.requireNonNull(conversation, "conversation");
        Objects.requireNonNull(zone, "zone");
        Objects.requireNonNull(locale, "locale");
        List<SidebarItem> rows = new ArrayList<>();
        for (RunningTask task : tasks.subList(0, Math.min(SHOWN, tasks.size()))) {
            rows.add(new SidebarItem(
                    new NodeKey.Task(conversation.source(), conversation.id(), task.id()),
                    task.label(),
                    Optional.empty(),
                    Optional.of(tooltip(task, zone, locale)),
                    SidebarItem.Kind.TASK,
                    false,
                    Optional.empty(),
                    false,
                    false,
                    new SidebarItem.Decoration.Task(task)));
        }
        int hidden = tasks.size() - SHOWN;
        if (hidden > 0) {
            rows.add(new SidebarItem(
                    new NodeKey.MoreTasks(conversation.source(), conversation.id()),
                    Msg.SIDEBAR_TASK_MORE.text(hidden),
                    Optional.empty(),
                    Optional.empty(),
                    SidebarItem.Kind.MORE_TASKS,
                    false,
                    Optional.empty(),
                    false,
                    false));
        }
        return rows;
    }

    // 종류(서브에이전트면 그 종류) · 이름 · 시작 시각. 이름은 escape 한다 — 사용자 글자가 태그로 읽히지 않게
    private static String tooltip(RunningTask task, ZoneId zone, Locale locale) {
        List<String> lines = new ArrayList<>();
        lines.add(
                switch (task.kind()) {
                    case SUBAGENT ->
                        task.type()
                                .map(Msg.SIDEBAR_TASK_SUBAGENT::text)
                                .orElseGet(Msg.SIDEBAR_TASK_SUBAGENT_UNTYPED::text);
                    case COMMAND -> Msg.SIDEBAR_TASK_COMMAND.text();
                });
        lines.add(task.label());
        task.started()
                .ifPresent(at -> lines.add(Msg.SIDEBAR_TASK_STARTED.text(ConversationDates.full(at, zone, locale))));
        return Html.tooltip(lines);
    }
}
