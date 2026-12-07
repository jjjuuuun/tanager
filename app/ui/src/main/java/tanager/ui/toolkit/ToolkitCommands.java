package tanager.ui.toolkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;
import tanager.application.port.in.QueryToolkitUseCase;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitView;
import tanager.ui.i18n.Msg;
import tanager.ui.notice.Notice;

/**
 * 도구함 동작 버튼의 실제 일(FR-TK-06, #218). 터미널에 입력은 {@link ToolkitTyping} 판정대로 포커스 창에 글자만 보낸다(Enter 없음). 파일 열기는
 * 지금 도구함이 읽은 원본 중 문서 · 설정 파일({@code .md} · {@code .json})만 OS 기본 편집기로 넘긴다 — 쓰지 않고 실행하지 않는다. 경로 복사는 그 환경의
 * 경로다.
 *
 * <p>EDT 에서 부른다. 열기는 {@code background} 에서 하고 실패 알림은 {@code ui} 로 돌아온다.
 */
public final class ToolkitCommands implements ToolkitActions {
    private static final System.Logger LOG = System.getLogger(ToolkitCommands.class.getName());
    private static final Set<String> ALLOWED = Set.of(".md", ".json");

    /** 포커스 창. 부를 때마다 지금 포커스 창을 본다. EDT 에서 부른다. */
    public interface Terminal {

        /** 실행 중인 셸의 환경. 셸이 없거나 끝났으면 empty. */
        Optional<ShellEnvironment> running();

        /** 셸 입력으로 바이트를 보낸다. 셸이 끝났으면 무시한다. */
        void send(byte[] bytes);

        /** 키보드 포커스를 그 창의 터미널로 옮긴다. */
        void focus();
    }

    /** 파일을 OS 기본 프로그램으로 연다. 블로킹될 수 있다 — EDT 에서 부르지 않는다. */
    @FunctionalInterface
    public interface Opener {
        void open(Path file) throws IOException;
    }

    private final QueryToolkitUseCase query;
    private final Supplier<Optional<ToolkitView>> view;
    private final Terminal terminal;
    private final Opener opener;
    private final Consumer<String> clipboard;
    private final Executor background;
    private final Executor ui;
    private final Consumer<Notice> notify;

    /**
     * @param view 지금 도구함이 보이는 것(조회한 경로 · 읽은 항목)
     * @param clipboard 글자를 클립보드에 넣는다(EDT)
     * @param notify 알림 아이콘에 더한다(EDT). 아는 경로는 통째로 넘긴다(#391)
     */
    public ToolkitCommands(
            QueryToolkitUseCase query,
            Supplier<Optional<ToolkitView>> view,
            Terminal terminal,
            Opener opener,
            Consumer<String> clipboard,
            Executor background,
            Executor ui,
            Consumer<Notice> notify) {
        this.query = Objects.requireNonNull(query, "query");
        this.view = Objects.requireNonNull(view, "view");
        this.terminal = Objects.requireNonNull(terminal, "terminal");
        this.opener = Objects.requireNonNull(opener, "opener");
        this.clipboard = Objects.requireNonNull(clipboard, "clipboard");
        this.background = Objects.requireNonNull(background, "background");
        this.ui = Objects.requireNonNull(ui, "ui");
        this.notify = Objects.requireNonNull(notify, "notify");
    }

    @Override
    public boolean canType(ToolkitItem item) {
        return decide(item)
                .filter(d -> !(d instanceof ToolkitTyping.Decision.Disabled))
                .isPresent();
    }

    @Override
    public void typeIntoTerminal(ToolkitItem item) {
        Optional<ToolkitTyping.Decision> decision = decide(item);
        if (decision.isEmpty()) {
            return;
        }
        switch (decision.get()) {
            case ToolkitTyping.Decision.Send(String text) -> {
                terminal.send(text.getBytes(StandardCharsets.UTF_8));
                terminal.focus();
            }
            case ToolkitTyping.Decision.Warn(ShellEnvironment itemEnv, ShellEnvironment paneEnv) ->
                notify.accept(Notice.warning(Msg.TOOLKIT_TYPE_OTHER_ENV.text(
                        item.name(), ToolkitWarnings.environment(itemEnv), ToolkitWarnings.environment(paneEnv))));
            case ToolkitTyping.Decision.Disabled _ -> {}
        }
    }

    @Override
    public void openFile(ToolkitItem item) {
        Objects.requireNonNull(item, "item");
        String source = item.source().file().path();
        if (!shown(item)) {
            LOG.log(System.Logger.Level.WARNING, "지금 도구함에 없는 항목은 열지 않는다");
            return;
        }
        if (!document(source)) {
            notify.accept(Notice.warning(Msg.TOOLKIT_OPEN_REFUSED.text(source)).at(source));
            return;
        }
        Optional<Path> host = query.hostFile(item.source());
        if (host.isEmpty()) {
            notify.accept(Notice.warning(Msg.TOOLKIT_OPEN_FAILED.text(source)).at(source));
            return;
        }
        Path file = host.get();
        background.execute(() -> {
            try {
                opener.open(file);
            } catch (IOException | RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "도구함 원본을 OS 편집기로 열지 못했다: " + file, e);
                ui.execute(() -> notify.accept(
                        Notice.warning(Msg.TOOLKIT_OPEN_FAILED.text(file)).at(file.toString())));
            }
        });
    }

    @Override
    public void copyPath(ToolkitItem item) {
        clipboard.accept(Objects.requireNonNull(item, "item").source().file().path());
    }

    private Optional<ToolkitTyping.Decision> decide(ToolkitItem item) {
        Objects.requireNonNull(item, "item");
        return view.get().map(shown -> ToolkitTyping.decide(item, shown.path().env(), terminal.running()));
    }

    // 지금 도구함이 읽은 원본만 연다 — 다른 곳에서 만든 항목으로 아무 파일이나 열지 않게
    private boolean shown(ToolkitItem item) {
        return view.get().map(v -> v.items().contains(item)).orElse(false);
    }

    private static boolean document(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        for (String extension : ALLOWED) {
            if (lower.endsWith(extension)) {
                return true;
            }
        }
        return false;
    }
}
