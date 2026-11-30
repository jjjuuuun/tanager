package tanager.ui.terminal;

import tanager.application.port.out.TerminalConfig;

/**
 * 터미널 글자의 임시 배율(#273, 보기 › 글자 크게 · 작게 · 원래 크기). 설정의 크기 값 위에 pt 단계를 더할 뿐 설정은 바꾸지 않는다. 결과 크기는 설정
 * 범위({@value TerminalConfig#MIN_SIZE} ~ {@value TerminalConfig#MAX_SIZE})를 넘지 않고, 끝에서 더 눌러도 단계가 쌓이지 않는다.
 *
 * @param steps 설정 크기에 더할 pt
 */
public record FontZoom(int steps) {
    /** 배율 없음. */
    public static final FontZoom NONE = new FontZoom(0);

    /** 설정 크기 {@code base} 에 이 배율을 얹은 크기. */
    public int size(int base) {
        return Math.clamp((long) base + steps, TerminalConfig.MIN_SIZE, TerminalConfig.MAX_SIZE);
    }

    /** 1pt 크게. 설정 크기 {@code base} 에서 이미 최대면 그대로. */
    public FontZoom bigger(int base) {
        return toward(base, 1);
    }

    /** 1pt 작게. 설정 크기 {@code base} 에서 이미 최소면 그대로. */
    public FontZoom smaller(int base) {
        return toward(base, -1);
    }

    /** 원래 크기. */
    public FontZoom reset() {
        return NONE;
    }

    // 지금 보이는 크기에서 한 칸 움직이고, 그 크기가 되는 단계로 맞춘다 — 끝을 넘은 단계가 남지 않게
    private FontZoom toward(int base, int delta) {
        int next = Math.clamp((long) size(base) + delta, TerminalConfig.MIN_SIZE, TerminalConfig.MAX_SIZE);
        return new FontZoom(next - base);
    }
}
