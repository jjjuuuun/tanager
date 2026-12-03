package tanager.ui.sidebar;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import tanager.domain.history.EnvironmentNode;
import tanager.domain.history.HistoryTree;
import tanager.domain.history.PinnedEntry;
import tanager.domain.history.TreeNode;

/** 트리 노드의 키(순수 계산). */
final class Nodes {
    private Nodes() {}

    /** 검색하지 않을 때 {@code tree} 의 모든 노드 키(위에서 아래로). */
    static Set<NodeKey> keys(HistoryTree tree) {
        return keys(tree, false);
    }

    /**
     * {@code tree} 를 그린 모든 줄의 키(위에서 아래로). '고정됨' 머리는 고정 항목이 있을 때만 있다. 대화가 붙은 폴더는 하위 폴더 앞에 대화 · 더 보기
     * 키가 온다 — 검색 중이면 맞은 대화만, 더 보기 없이({@link ConversationRows}).
     */
    static Set<NodeKey> keys(HistoryTree tree, boolean searching) {
        Set<NodeKey> keys = new LinkedHashSet<>();
        if (!tree.pinned().isEmpty()) {
            keys.add(new NodeKey.PinnedSection());
            for (PinnedEntry pinned : tree.pinned()) {
                keys.add(new NodeKey.Pinned(pinned.entry().path()));
            }
        }
        for (EnvironmentNode env : tree.environments()) {
            keys.add(new NodeKey.Environment(env.env()));
            collect(env.children(), searching, keys);
        }
        return keys;
    }

    static NodeKey keyOf(TreeNode.Folder folder) {
        return new NodeKey.Folder(folder.path());
    }

    static NodeKey keyOf(TreeNode.Conversation conversation) {
        return new NodeKey.Conversation(
                conversation.conversation().source(),
                conversation.conversation().id());
    }

    /** 대화 줄들의 키(대화 → 더 보기). */
    private static List<NodeKey> keysOf(ConversationRows conversations) {
        List<NodeKey> keys = new ArrayList<>();
        for (TreeNode.Conversation row : conversations.rows()) {
            keys.add(keyOf(row));
        }
        if (conversations.more().isPresent()) {
            keys.add(new NodeKey.MoreConversations(conversations.folder()));
        }
        return keys;
    }

    // 대화 · 더 보기는 폴더가 맡는다 — 검색 중에는 맞은 대화만 줄이 된다
    private static void collect(List<TreeNode> nodes, boolean searching, Set<NodeKey> keys) {
        for (TreeNode node : nodes) {
            switch (node) {
                case TreeNode.Folder folder -> {
                    keys.add(keyOf(folder));
                    keys.addAll(keysOf(ConversationRows.of(folder, searching)));
                    collect(folders(folder), searching, keys);
                }
                case TreeNode.Conversation _, TreeNode.MoreConversations _ -> {}
            }
        }
    }

    /** {@code folder} 의 하위 폴더(순서 그대로). */
    static List<TreeNode> folders(TreeNode.Folder folder) {
        List<TreeNode> out = new ArrayList<>();
        for (TreeNode child : folder.children()) {
            if (child instanceof TreeNode.Folder) {
                out.add(child);
            }
        }
        return out;
    }
}
