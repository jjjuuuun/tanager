package tanager.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import javax.swing.JLabel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.ui.i18n.Msg;
import tanager.ui.notice.Notice;

/** 산출물 · Claude 데이터 줄을 OS 로 연 결과 → 알림(#391). 경로를 아니 문장에서 찾지 않고 넘긴다. */
class FileOpenNoticeTest {
    private static final String SHOWN = "/tmp/claude-1000/s/my dir/git_tab2.py";

    @Test
    @DisplayName("파일을 그대로 열었으면 알림이 없다")
    void openedIsQuiet() {
        assertThat(FileOpenNotice.of(FileOpenNotice.Outcome.OPENED, SHOWN)).isEmpty();
    }

    @Test
    @DisplayName("실행될 수 있는 파일이라 담긴 폴더를 열었으면 정보 알림 · 경로 그대로(공백 포함)")
    void folderInsteadIsInfo() {
        assertThat(FileOpenNotice.of(FileOpenNotice.Outcome.FOLDER_INSTEAD, SHOWN))
                .contains(Notice.info(Msg.FILES_FOLDER_INSTEAD.text(SHOWN)).at(SHOWN));
    }

    @Test
    @DisplayName("열지 못했으면 주의 알림 · 경로 — 사용자 동작의 실패라 같은 파일을 또 열면 다시 알린다")
    void failedIsWarning() {
        assertThat(FileOpenNotice.of(FileOpenNotice.Outcome.FAILED, SHOWN))
                .contains(Notice.warning(Msg.FILES_OPEN_FAILED.text(SHOWN)).at(SHOWN));
    }

    @Test
    @DisplayName("상태줄에는 알림 문장 칸이 없다 — 글자 칸은 포커스 창 글자(statusLeft) 하나뿐이다(#391 회귀)")
    void statusBarHasNoNoticeLabel() {
        // when — 메인 창의 글자 칸 필드
        String[] labels = Arrays.stream(MainWindow.class.getDeclaredFields())
                .filter(field -> JLabel.class.isAssignableFrom(field.getType()))
                .filter(field -> !Modifier.isStatic(field.getModifiers()))
                .map(Field::getName)
                .toArray(String[]::new);

        // then
        assertThat(labels).containsExactly("statusLeft");
    }
}
