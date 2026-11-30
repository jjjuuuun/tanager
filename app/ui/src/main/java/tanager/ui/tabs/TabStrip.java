package tanager.ui.tabs;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 탭 줄의 순수 판정(#181): 탭 폭 · 말줄임 · 넘침 · 누른 탭 · 끼울 자리 · 스크롤. 치수는 사용자가 고른 제목 표시줄 시안 A(ADR-0006)다. 크기 테마
 * 토큰이 없어 px 상수로 둔다(경계선 띠 {@code LayoutView.HIT_PX} 와 같은 방식).
 *
 * <p>가로 좌표는 둘이다. 탭의 {@code x} 는 스크롤과 상관없는 내용 좌표(첫 탭 = 0)이고, {@link Row#hit} 등이 받는 {@code x} 는 막대 좌표다 — 막대
 * 좌표 = {@code viewportX + 내용 좌표 − offset}.
 */
public final class TabStrip {
    /** 탭 최소 폭. */
    static final int MIN_WIDTH = 96;
    /** 탭 최대 폭. 넘는 이름은 말줄임. */
    static final int MAX_WIDTH = 200;
    /** 탭 사이 간격. */
    static final int GAP = 2;
    /** 탭 안 왼쪽 여백. */
    static final int PAD_LEFT = 12;
    /** 탭 안 오른쪽 여백(닫기 칸 뒤). */
    static final int PAD_RIGHT = 6;
    /** 닫기 칸 폭. × 가 보이지 않아도 비워 두어 마우스를 올려도 폭이 바뀌지 않는다. */
    static final int CLOSE_BOX = 20;
    /** + 버튼 폭. */
    static final int PLUS = 28;
    /** ▾ 셸 고르기 버튼 폭(+ 바로 오른쪽, #273). */
    static final int SHELLS = 20;
    /** + 앞 간격(마지막 탭 · › 뒤). */
    static final int PLUS_GAP = 6;
    /** ‹ › 버튼 폭. */
    static final int ARROW = 24;
    /** 이름 칸 최소 폭. */
    static final int EDITOR_MIN = 112;
    /** 말줄임 글자. */
    static final String ELLIPSIS = "…";

    private static final int TEXT_MAX = MAX_WIDTH - PAD_LEFT - CLOSE_BOX - PAD_RIGHT;

    private TabStrip() {}

    /** 탭 하나의 글자: 보일 글자와 굵게 여부. */
    public record Label(String text, boolean strong) {
        public Label {
            Objects.requireNonNull(text, "text");
        }

        /** {@code title} 의 글자. */
        public static Label of(TabTitle title) {
            return new Label(title.text(), title.strong());
        }
    }

    /**
     * 놓인 탭 하나.
     *
     * @param x 내용 좌표(첫 탭 = 0)
     * @param shown 탭에 보일 글자 — 잘렸으면 끝이 {@value #ELLIPSIS}
     */
    public record Slot(int index, int x, int width, String shown, boolean truncated) {
        public Slot {
            Objects.requireNonNull(shown, "shown");
        }

        int end() {
            return x + width;
        }

        int center() {
            return x + width / 2;
        }

        // 닫기 칸의 내용 좌표 범위 [closeX, closeX + CLOSE_BOX)
        int closeX() {
            return end() - PAD_RIGHT - CLOSE_BOX;
        }
    }

    /**
     * 탭 줄 하나의 배치. 넘치지 않으면 ‹ › 가 없고({@code viewportX} = 0) + 는 마지막 탭 {@value #PLUS_GAP} 오른쪽이다. 넘치면 탭 폭은
     * 그대로 두고 ‹ 를 왼쪽 끝, › 를 보이는 영역 오른쪽, + 를 막대 오른쪽 끝에 둔다.
     *
     * @param width 막대 폭
     * @param viewportX 탭이 보이는 영역의 시작(막대 좌표)
     * @param plusX + 의 시작(막대 좌표)
     */
    public record Row(List<Slot> slots, int width, boolean overflow, int viewportX, int viewportWidth, int plusX) {
        public Row {
            slots = List.copyOf(slots);
        }

        /** 모든 탭을 이은 폭. */
        public int contentWidth() {
            return slots.isEmpty() ? 0 : slots.getLast().end();
        }

        /** › 의 시작(막대 좌표). 넘치지 않으면 의미가 없다. */
        public int rightArrowX() {
            return viewportX + viewportWidth;
        }

        /** ▾ 의 시작(막대 좌표). + 바로 오른쪽이다. */
        public int shellsX() {
            return plusX + PLUS;
        }

        /** 넘치지 않고 다 보이는 폭(탭 + 간격 + + ▾). */
        public int preferredWidth() {
            return contentWidth() + PLUS_GAP + PLUS + SHELLS;
        }

        /** 막대 좌표 {@code x} 의 탭. 보이는 영역 밖 · 탭 사이 간격이면 비어 있다. */
        public Optional<Integer> hit(int x, int offset) {
            if (x < viewportX || x >= viewportX + viewportWidth) {
                return Optional.empty();
            }
            int content = x - viewportX + clamp(offset);
            for (Slot slot : slots) {
                if (content >= slot.x() && content < slot.end()) {
                    return Optional.of(slot.index());
                }
            }
            return Optional.empty();
        }

        /** 막대 좌표 {@code x} 에 놓을 때 끼울 자리(0 ~ 탭 수). 탭 가운데보다 앞이면 그 탭 앞, 가운데부터는 뒤다. */
        public int dropIndex(int x, int offset) {
            int content = x - viewportX + clamp(offset);
            int index = 0;
            for (Slot slot : slots) {
                if (content >= slot.center()) {
                    index = slot.index() + 1;
                }
            }
            return index;
        }

        /** 막대 좌표 {@code x} 가 탭 {@code index} 의 닫기 칸 안인가. */
        public boolean onClose(int index, int x, int offset) {
            if (index < 0 || index >= slots.size()) {
                return false;
            }
            Slot slot = slots.get(index);
            int content = x - viewportX + clamp(offset);
            return content >= slot.closeX() && content < slot.closeX() + CLOSE_BOX;
        }

        /** 스크롤 위치를 0 ~ (내용 폭 − 보이는 폭)으로 고정한다. 넘치지 않으면 0. */
        public int clamp(int offset) {
            int max = Math.max(0, contentWidth() - viewportWidth);
            return overflow ? Math.max(0, Math.min(offset, max)) : 0;
        }

        /** 탭 {@code index} 가 다 보이게 하는 스크롤 위치. 이미 보이면 그대로. */
        public int reveal(int index, int offset) {
            if (index < 0 || index >= slots.size()) {
                return clamp(offset);
            }
            Slot slot = slots.get(index);
            int next = clamp(offset);
            if (slot.x() < next) {
                next = slot.x();
            } else if (slot.end() > next + viewportWidth) {
                next = slot.end() - viewportWidth;
            }
            return clamp(next);
        }

        /** ‹ › · 휠 한 칸: {@code direction} 쪽(양수 = 뒤) 다음 탭의 시작으로. */
        public int step(int offset, int direction) {
            int now = clamp(offset);
            if (direction > 0) {
                for (Slot slot : slots) {
                    if (slot.x() > now) {
                        return clamp(slot.x());
                    }
                }
                return clamp(contentWidth());
            }
            int next = 0;
            for (Slot slot : slots) {
                if (slot.x() < now) {
                    next = slot.x();
                }
            }
            return clamp(next);
        }

        /** 탭 {@code index} 자리에 띄울 이름 칸 폭: 탭 폭, 최소 {@value #EDITOR_MIN}. */
        public int editorWidth(int index) {
            return Math.max(EDITOR_MIN, slots.get(index).width());
        }
    }

    /** {@code labels} 를 폭 {@code width} 의 막대에 놓는다. */
    public static Row layout(List<Label> labels, int width, TextMeasure measure) {
        Objects.requireNonNull(labels, "labels");
        Objects.requireNonNull(measure, "measure");
        List<Slot> slots = new ArrayList<>();
        int x = 0;
        for (int i = 0; i < labels.size(); i++) {
            Label label = labels.get(i);
            String shown = fit(label, measure);
            boolean truncated = !shown.equals(label.text());
            // 잘린 탭은 최대 폭을 다 쓴다 — 말줄임 글자 폭만큼 줄어 보이지 않게
            int tab = truncated
                    ? MAX_WIDTH
                    : Math.clamp(
                            (long) PAD_LEFT + measure.width(shown, label.strong()) + CLOSE_BOX + PAD_RIGHT,
                            MIN_WIDTH,
                            MAX_WIDTH);
            slots.add(new Slot(i, x, tab, shown, truncated));
            x += tab + GAP;
        }
        int content = slots.isEmpty() ? 0 : slots.getLast().end();
        if (content + PLUS_GAP + PLUS + SHELLS <= width) {
            return new Row(slots, width, false, 0, content, content + PLUS_GAP);
        }
        int viewport = Math.max(0, width - ARROW - ARROW - PLUS_GAP - PLUS - SHELLS);
        return new Row(slots, width, true, ARROW, viewport, width - PLUS - SHELLS);
    }

    /** 끼울 자리 {@code insertAt}(0 ~ 탭 수)에 탭 {@code from} 을 놓을 때 {@code moveTab} 의 toIndex. 자기 뒤 자리면 하나 당긴다. */
    public static int moveTarget(int from, int insertAt) {
        return insertAt > from ? insertAt - 1 : insertAt;
    }

    // 글자 칸(TEXT_MAX)에 들어가게 끝을 … 로 자른다. 코드 포인트 단위로 자른다(이모지 반쪽이 남지 않게)
    private static String fit(Label label, TextMeasure measure) {
        String text = label.text();
        if (measure.width(text, label.strong()) <= TEXT_MAX) {
            return text;
        }
        int[] points = text.codePoints().toArray();
        for (int keep = points.length - 1; keep > 0; keep--) {
            String cut = new String(points, 0, keep) + ELLIPSIS;
            if (measure.width(cut, label.strong()) <= TEXT_MAX) {
                return cut;
            }
        }
        return ELLIPSIS;
    }
}
