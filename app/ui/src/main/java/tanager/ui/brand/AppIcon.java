package tanager.ui.brand;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import tanager.ui.theme.LogoColors;
import tanager.ui.theme.SoftTheme;

/**
 * 앱 아이콘(#114): 창 · 작업 표시줄 · Alt+Tab({@code Window.setIconImages})과 exe · MSI 의 {@code .ico} 가 같은 그림이다. 앱의 얼굴이라 UI
 * 테마를 따라 바뀌지 않고 다크(Midnight) 색으로 고정한다 — 고정된 exe 아이콘과 실행 중 작업 표시줄 아이콘이 달라 보이지 않게.
 */
public final class AppIcon {
    /** 화면 배율 100 · 125 · 150 · 200 · 250% 의 작은 아이콘(16 · 20 · 24 · 32 · 40)과 큰 아이콘(32 · 48 · 64), 탐색기 큰 아이콘 256. */
    public static final List<Integer> SIZES = List.of(16, 20, 24, 32, 40, 48, 64, 256);

    private AppIcon() {}

    /** {@link #SIZES} 순서의 그림들. 부를 때마다 새로 그린다. */
    public static List<BufferedImage> images() {
        LogoColors colors = LogoColors.of(SoftTheme.DARK);
        List<BufferedImage> images = new ArrayList<>(SIZES.size());
        for (int size : SIZES) {
            images.add(Logo.image(size, colors));
        }
        return List.copyOf(images);
    }
}
