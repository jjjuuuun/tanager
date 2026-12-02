package tanager.adapter.toolkit.claude;

import java.util.List;
import java.util.OptionalInt;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitScope;
import tanager.domain.toolkit.ToolkitWarning.Malformed.Problem;

/**
 * 서브에이전트 {@code .claude/agents/**}{@code /*.md}(Claude Code 는 하위 폴더까지 읽는다). 이름은 프런트매터 {@code name}. Claude
 * Code 문서(sub-agents, 2026-12-02 확인)대로 {@code name} 이 없는 파일은 옆에 둔 문서로 보고 빼며, {@code name} 은 있는데 {@code
 * description} 이 없거나 프런트매터가 깨진 파일은 쓰이지 않으므로 경고만 싣는다(#325). 속성은 {@code model} · {@code tools}.
 */
final class AgentReader implements ClaudeReader {

    @Override
    public void read(ClaudeLayout layout, Collector out) {
        for (ClaudeLayout.Root root : layout.roots()) {
            root.dir()
                    .child("agents")
                    .ifPresent(agents -> MarkdownTree.walk(
                            out,
                            agents,
                            (file, path) -> out.frontmatter(file).ifPresent(fm -> add(root.scope(), file, fm, out))));
        }
    }

    private static void add(ToolkitScope scope, Location file, Frontmatter fm, Collector out) {
        if (fm.text("name", ToolkitItem.MAX_NAME_CODE_POINTS).isEmpty()) {
            return;
        }
        if (fm.text("description", ToolkitItem.MAX_DESCRIPTION_CODE_POINTS).isEmpty()) {
            out.malformed(file, new FormatError(OptionalInt.empty(), Problem.NO_DESCRIPTION));
            return;
        }
        out.item(ClaudeItems.item(
                ToolkitKind.SUBAGENT,
                scope,
                ClaudeItems.declaredName(fm, file.name()),
                fm,
                file,
                List.of("model", "tools")));
    }
}
