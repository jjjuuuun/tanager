package tanager.domain.history;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** 환경 노드 아래의 트리 노드 — 폴더, 그 폴더의 이전 대화와 "더 보기". 열린 셸 창은 트리에 없다(#322). */
public sealed interface TreeNode {

    /**
     * 폴더. 자식 하나뿐인 방문 없는 폴더는 자식과 합쳐 한 줄이 되므로 {@code label} 은 여러 세그먼트일 수 있고, {@code path} 는 그
     * 마지막 세그먼트의 경로다. {@code visit} 은 보이는 방문 기록(숨긴 항목은 showHidden 일 때만). 자식 폴더의 경로는 모두 path 아래.
     *
     * <p>표기(대소문자): 방문 노드의 {@code path} 는 방문 기록의 표기다. 방문 없는 노드는 그 아래의 보이는 방문 경로 중 문자열 순서로 가장
     * 앞선 것의 앞부분을 쓴다. {@code label} 은 {@code path().path()} 의 끝부분과 글자까지 같다(환경 바로 아래 폴더는 전체 경로).
     *
     * <p>주의: 펼침 · 선택 상태는 {@code label} 이 아니라 {@code path}({@link WorkspacePath}) 로 기억한다. 라벨은 압축 여부와 표기가
     * 바뀌면(형제가 생기거나 다른 표기로 방문하면) 달라진다.
     *
     * <p>{@code missing} 은 방문 기록이 있는 폴더가 더 이상 없다고 확인됐는지다(FR-HIS-08). 모르면 {@code false}.
     *
     * <p>{@code conversations} 는 이 폴더에 붙을 수 있는 이전 대화의 수다 — 보일 수 · 펼침 · 검색어와 상관없다(사이드바의 "대화 N" · "대화 2 /
     * 40", #219). 보관한 대화는 세지 않는다(#377). 대화를 보이지 않는 조건(보일 수 0)이면 0.
     *
     * <p>{@code archived} 는 이 폴더에 붙을 수 있는 대화 중 보관한 것의 수다("보관한 대화 보기 (N)", #377) — 실행 중이라 이미 보이는 것은 뺀다. 불변식: conversations ≥ 0 ·
     * archived ≥ 0.
     */
    record Folder(
            WorkspacePath path,
            String label,
            Optional<VisitedDirectory> visit,
            boolean matched,
            List<TreeNode> children,
            boolean missing,
            int conversations,
            int archived)
            implements TreeNode {
        public Folder {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(visit, "visit");
            if (label.isBlank()) {
                throw new IllegalArgumentException("폴더 라벨이 비어 있다: " + path);
            }
            if (conversations < 0) {
                throw new IllegalArgumentException("폴더의 대화 수는 0 이상이어야 한다: " + conversations);
            }
            if (archived < 0) {
                throw new IllegalArgumentException("폴더의 보관한 대화 수는 0 이상이어야 한다: " + archived);
            }
            children = List.copyOf(children);
        }

        /** 보관한 대화가 없는 폴더. */
        public Folder(
                WorkspacePath path,
                String label,
                Optional<VisitedDirectory> visit,
                boolean matched,
                List<TreeNode> children,
                boolean missing,
                int conversations) {
            this(path, label, visit, matched, children, missing, conversations, 0);
        }

        /** 대화가 붙지 않은 폴더. */
        public Folder(
                WorkspacePath path,
                String label,
                Optional<VisitedDirectory> visit,
                boolean matched,
                List<TreeNode> children,
                boolean missing) {
            this(path, label, visit, matched, children, missing, 0);
        }

        /** 사라졌다고 확인되지 않은 폴더. */
        public Folder(
                WorkspacePath path,
                String label,
                Optional<VisitedDirectory> visit,
                boolean matched,
                List<TreeNode> children) {
            this(path, label, visit, matched, children, false);
        }
    }

    /**
     * 방문 폴더 아래의 이전 대화(FR-TK-09). 폴더의 자식 맨 앞(하위 폴더 앞)에 최근 순으로 온다(#322). {@code matched} 는 검색 중에 보이는 이름이
     * 검색어에 맞았는지다(검색하지 않으면 늘 {@code false}). {@code running} 은 지금 이 앱의 창에서 실행 중인 대화인지다. {@code name} 은 Tanager 에서
     * 바꾼 이름, {@code archived} 는 보관한 대화인지다(#377 — 보관한 대화는 실행 중이거나 "보관한 대화 보기"일 때만 온다).
     */
    record Conversation(
            PastConversation conversation, boolean matched, boolean running, Optional<Alias> name, boolean archived)
            implements TreeNode {
        public Conversation {
            Objects.requireNonNull(conversation, "conversation");
            Objects.requireNonNull(name, "name");
        }

        /** 이름을 바꾸지 않고 보관하지 않은 대화. */
        public Conversation(PastConversation conversation, boolean matched, boolean running) {
            this(conversation, matched, running, Optional.empty(), false);
        }

        /** 보일 이름: Tanager 이름 > 도구 안의 이름({@code /rename}) > 첫 메시지 요약. 모두 없으면 empty. */
        public Optional<String> label() {
            return new ConversationLabel(name, archived).shownName(conversation);
        }

        /** 검색어에 맞지 않고 실행 중이 아닌 대화. */
        public Conversation(PastConversation conversation) {
            this(conversation, false, false);
        }
    }

    /** {@code folder} 의 보일 수를 넘어 감춘 대화 수("더 보기"). 대화들 바로 뒤에 하나만 온다. 불변식: hidden ≥ 1. */
    record MoreConversations(WorkspacePath folder, int hidden) implements TreeNode {
        public MoreConversations {
            Objects.requireNonNull(folder, "folder");
            if (hidden < 1) {
                throw new IllegalArgumentException("감춘 대화 수는 1 이상이어야 한다: " + hidden);
            }
        }
    }
}
