package tanager.ui.sidebar;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import tanager.domain.history.Alias;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.TreeNode;
import tanager.domain.history.VisitedDirectory;
import tanager.domain.history.WorkspacePath;
import tanager.ui.html.Html;
import tanager.ui.i18n.Msg;
import tanager.ui.motion.Loading;

/** 사이드바 노드의 글자 · 툴팁(순수 계산, #84). */
final class SidebarText {
    static final String PINNED_SECTION = Msg.SIDEBAR_PINNED.text();
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    // 툴팁에 보일 세션 ID 앞부분
    private static final int ID_PREFIX = 8;

    private SidebarText() {}

    /** "WSL · 배포판" 또는 "Windows". */
    static String environment(ShellEnvironment env) {
        return switch (env) {
            case ShellEnvironment.Wsl(String distro) -> "WSL · " + distro;
            case ShellEnvironment.Windows _ -> "Windows";
        };
    }

    /** 전체 경로, 방문 기록이 있으면 " · 방문 N회 · 최근 날짜 시각"(현지 시각). */
    static String folderTooltip(WorkspacePath path, Optional<VisitedDirectory> visit, ZoneId zone) {
        return visit.map(v -> Msg.SIDEBAR_FOLDER_VISITS.text(
                        path.path(), v.visitCount(), WHEN.format(v.lastVisited().atZone(zone))))
                .orElse(path.path());
    }

    /** {@link #folderTooltip(WorkspacePath, Optional, ZoneId)} 에, 사라진 경로면 " · 이 경로가 더 이상 없다"를 붙인다(#186). */
    static String folderTooltip(WorkspacePath path, Optional<VisitedDirectory> visit, ZoneId zone, boolean missing) {
        String tooltip = folderTooltip(path, visit, zone);
        return missing ? Msg.SIDEBAR_FOLDER_MISSING.text(tooltip) : tooltip;
    }

    /** Claude Code 가 쓴 폴더면 툴팁 끝에 " · Claude Code 사용"(#219). */
    static String claudeTooltip(String tooltip, boolean claudeCode) {
        return claudeCode ? Msg.SIDEBAR_FOLDER_CLAUDE.text(tooltip) : tooltip;
    }

    /**
     * 대화 툴팁(시안 B): 전체 요약(줄바꿈, 툴팁 기준 폭 — {@link tanager.ui.theme.Spacing#TOOLTIP_WIDTH}) · 절대 시각과 세션 ID 앞 8자 · (실행 중이면 그 사실) · 더블클릭 안내. HTML 이며 요약은 이스케이프한다.
     */
    static String conversationTooltip(PastConversation conversation, boolean running, ZoneId zone, Locale locale) {
        return conversationTooltip(
                conversation, ConversationText.summary(conversation), Optional.empty(), running, false, zone, locale);
    }

    /**
     * 트리의 대화 줄 툴팁 — 보이는 이름(#377)으로, 이름이 첫 메시지 요약과 다르면 요약을 한 줄 더 보이고, 보관한 대화면 그 사실을 붙인다.
     */
    static String conversationTooltip(TreeNode.Conversation row, ZoneId zone, Locale locale) {
        String label = ConversationText.label(row);
        Optional<String> firstMessage = row.conversation().title().filter(title -> !title.equals(label));
        return conversationTooltip(
                row.conversation(), label, firstMessage, row.running(), row.archived(), zone, locale);
    }

    private static String conversationTooltip(
            PastConversation conversation,
            String summary,
            Optional<String> firstMessage,
            boolean running,
            boolean archived,
            ZoneId zone,
            Locale locale) {
        String id = conversation.id().value();
        String shortId = id.substring(0, Math.min(ID_PREFIX, id.length()));
        // 긴 요약은 툴팁 기준 폭에서 낱말 사이로 줄을 바꾼다(#306 — 전의 <div style="width"> 는 한글을 글자마다 끊었다)
        StringBuilder html = new StringBuilder("<html>");
        for (String line : Html.tooltipLines(summary)) {
            html.append(Html.escape(line)).append("<br>");
        }
        if (firstMessage.isPresent()) {
            for (String line : Html.tooltipLines(Msg.SIDEBAR_CONVERSATION_FIRST_MESSAGE.text(firstMessage.get()))) {
                html.append(Html.escape(line)).append("<br>");
            }
        }
        return html
                + Html.escape(ConversationDates.full(conversation.lastActive(), zone, locale)) + " · "
                + Html.escape(Msg.SIDEBAR_CONVERSATION_SESSION.text(shortId)) + "<br>"
                + (running ? Html.escape(Msg.SIDEBAR_CONVERSATION_RUNNING.text()) + "<br>" : "")
                + (archived ? Html.escape(Msg.SIDEBAR_CONVERSATION_ARCHIVED.text()) + "<br>" : "")
                + Html.escape(Msg.SIDEBAR_CONVERSATION_TIP_RESUME.text()) + "</html>";
    }

    /** 대화를 처음 읽는 중인 줄의 툴팁: 원래 툴팁(환경 줄은 환경 이름) 뒤에 " · 대화 불러오는 중…", 10초가 넘으면 " · 아직 대화를 읽는 중…"(#387). */
    static String loadingTooltip(String tooltip, Loading.Stage stage) {
        return switch (stage) {
            case READING -> Msg.SIDEBAR_LOADING_TIP.text(tooltip);
            case SLOW -> Msg.SIDEBAR_LOADING_SLOW_TIP.text(tooltip);
        };
    }

    /** 별칭(보조 글자). */
    static Optional<String> secondary(Optional<Alias> alias) {
        return alias.map(Alias::value);
    }
}
