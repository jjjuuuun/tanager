package tanager.ui.usage;

import java.time.InstantSource;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;
import tanager.application.port.in.UsageReport;
import tanager.application.port.in.WatchUsageUseCase;
import tanager.application.port.out.Subscription;
import tanager.application.port.out.UsageSetup;
import tanager.ui.chrome.ChromeButton;
import tanager.ui.chrome.ChromeIcon;
import tanager.ui.chrome.ClickCard;
import tanager.ui.i18n.Messages;
import tanager.ui.motion.Motion;
import tanager.ui.notice.Notice;
import tanager.ui.status.LevelTone;

/**
 * 레일 아래쪽 사용률 아이콘(FR-TK-11, #326): 두 한도 중 높은 쪽의 단계 색이고, 누르면 막대가 뜬다. 값은 유스케이스가 주기마다 준다. EDT 에서만
 * 만진다.
 */
public final class UsageView {
    private static final int ICON = 16;

    private final WatchUsageUseCase usage;
    private final ChromeButton button;
    private final InstantSource clock;
    private final UsageText text;
    private final Executor ui;
    private final Consumer<String> clipboard;
    private final Consumer<List<Notice>> notices;
    private final UsageCard card;
    private final ClickCard popup;
    private UsageReport report = UsageReport.none();

    /**
     * @param button 레일의 사용률 버튼
     * @param ui EDT 로 넘기는 실행기
     * @param clipboard 글자를 클립보드에 넣는다
     * @param notices 알림 아이콘에 더한다(자동 연결 결과, #390 · #391)
     */
    public UsageView(
            WatchUsageUseCase usage,
            ChromeButton button,
            Supplier<Motion> motion,
            InstantSource clock,
            Locale locale,
            ZoneId zone,
            Executor ui,
            Consumer<String> clipboard,
            Consumer<List<Notice>> notices) {
        this(usage, button, motion, clock, new UsageText(Messages.of(locale), zone), ui, clipboard, notices);
    }

    UsageView(
            WatchUsageUseCase usage,
            ChromeButton button,
            Supplier<Motion> motion,
            InstantSource clock,
            UsageText text,
            Executor ui,
            Consumer<String> clipboard,
            Consumer<List<Notice>> notices) {
        this.usage = Objects.requireNonNull(usage, "usage");
        this.button = Objects.requireNonNull(button, "button");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.text = Objects.requireNonNull(text, "text");
        this.ui = Objects.requireNonNull(ui, "ui");
        this.clipboard = Objects.requireNonNull(clipboard, "clipboard");
        this.notices = Objects.requireNonNull(notices, "notices");
        this.card = new UsageCard(motion, new CardActions());
        this.popup = new ClickCard(button, card, this::render);
    }

    /** 읽기를 시작한다. 해제하면 멈춘다. */
    public Subscription start() {
        return usage.subscribe(next -> {
            report = next;
            render();
            List<Notice> said = text.notices(next);
            if (!said.isEmpty()) {
                notices.accept(said);
            }
        });
    }

    /** 창이 활성화됐다 — 그사이 남긴 값이 있을 수 있다. */
    public void refresh() {
        usage.refresh();
    }

    private void render() {
        button.setIcon(new ChromeIcon(
                ChromeIcon.Shape.USAGE, ICON, report.level(clock.instant()).map(LevelTone::of)));
        card.show(text.of(report, clock.instant()));
        popup.place();
    }

    private final class CardActions implements UsageCard.Actions {
        @Override
        public void refresh(Runnable done) {
            usage.refresh().whenComplete((ok, failure) -> ui.execute(done));
        }

        @Override
        public void connect() {
            popup.hide();
            usage.setups()
                    .whenComplete((setups, failure) -> ui.execute(() -> UsageSetupPanel.open(
                            button, Optional.ofNullable(setups).orElse(List.<UsageSetup>of()), clipboard)));
        }
    }

    UsageCard card() {
        return card;
    }
}
