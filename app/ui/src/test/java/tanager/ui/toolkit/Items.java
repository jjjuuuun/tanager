package tanager.ui.toolkit;

import java.util.List;
import java.util.Optional;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.Attribute;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.SourceRef;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitScope;
import tanager.domain.toolkit.ToolkitView;

/** 도구함 테스트용 항목 · 뷰. */
final class Items {
    static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    static final ProviderId CLAUDE = new ProviderId("claude-code");
    static final ProviderId CODEX = new ProviderId("codex");
    static final WorkspacePath WORK = path("/home/me/work");

    private Items() {}

    static WorkspacePath path(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    static ToolkitItem item(ToolkitKind kind, String name, ToolkitScope scope) {
        return item(CLAUDE, kind, name, scope, Optional.empty());
    }

    static ToolkitItem item(
            ProviderId provider, ToolkitKind kind, String name, ToolkitScope scope, Optional<String> description) {
        return new ToolkitItem(
                provider,
                kind,
                name,
                scope,
                description,
                new SourceRef(path("/home/me/work/.claude/" + scope.name().toLowerCase(java.util.Locale.ROOT) + "/"
                        + name + ".md")),
                List.<Attribute>of(),
                false);
    }

    static ToolkitView view(ToolkitItem... items) {
        return new ToolkitView(WORK, List.of(items), List.of());
    }
}
