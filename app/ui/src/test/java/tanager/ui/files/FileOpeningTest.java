package tanager.ui.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/** 열기에서 OS 에 넘길 것(#330). */
class FileOpeningTest {
    private static FileOpening.Plan plan(String name, boolean folder) {
        WorkspacePath path = WorkspacePath.of(new ShellEnvironment.Wsl("Ubuntu"), "/w/" + name)
                .value()
                .orElseThrow();
        return FileOpening.plan(
                new FileNode.Target(path, folder ? FileNode.Opens.FOLDER : FileNode.Opens.FILE, true),
                Path.of("w", name));
    }

    @Test
    @DisplayName("문서 · 이미지는 그 파일을, 폴더는 그 폴더를 연다")
    void opensDocumentsAndFolders() {
        assertThat(plan("보고서.MD", false)).isEqualTo(new FileOpening.Plan(Path.of("w", "보고서.MD"), false));
        assertThat(plan("a.png", false).folderInstead()).isFalse();
        assertThat(plan("agent-a1.exe", true)).isEqualTo(new FileOpening.Plan(Path.of("w", "agent-a1.exe"), false));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"run.bat", "a.ps1", "a.js", "a.py", "a.exe", "a.lnk", "a.jar", "a.sh", "Makefile", "a.md.vbs"})
    @DisplayName("열기가 곧 실행일 수 있는 파일은 담긴 폴더를 연다 — AI 가 만든 파일을 실행하지 않는다")
    void neverExecutes(String name) {
        assertThat(plan(name, false)).isEqualTo(new FileOpening.Plan(Path.of("w"), true));
    }
}
