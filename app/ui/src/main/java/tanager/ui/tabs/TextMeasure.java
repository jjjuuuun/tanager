package tanager.ui.tabs;

/** 글자 폭(px)을 잰다. 탭 줄 판정({@link TabStrip})을 글꼴 없이 시험하려고 둔다. */
@FunctionalInterface
public interface TextMeasure {
    /** {@code text} 의 폭. {@code strong} 이면 굵은 글꼴로 잰다. */
    int width(String text, boolean strong);
}
