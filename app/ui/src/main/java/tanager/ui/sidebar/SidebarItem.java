package tanager.ui.sidebar;

import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.RunningTask;
import tanager.ui.motion.Loading;

/**
 * 사이드바 트리 노드 하나가 보일 모양(JTree 노드의 사용자 객체).
 *
 * @param key 펼침 · 선택을 이어 갈 정체
 * @param label 본 글자
 * @param secondary 보조 글자(별칭)
 * @param tooltip 툴팁
 * @param kind 그리는 방식
 * @param matched 검색어에 맞았는지(강조색으로 그린다)
 * @param target 메뉴를 열면 무엇을 다루는지(고정됨 머리는 메뉴가 없다)
 * @param hidden 숨긴 항목인지(숨긴 폴더 보기에서 흐리게 그린다). 대화 줄이면 보관한 대화인지다(#377)
 * @param missing 더 이상 없다고 확인된 경로인지(흐리게 그린다, #186). 열기 메뉴는 그대로다 — 열면 홈에서 띄우고 알린다
 * @param decoration 줄 오른쪽에 붙는 것(Claude 사용 표시 · 대화 날짜 #219, 대화를 처음 읽는 중 #387)
 */
record SidebarItem(
        NodeKey key,
        String label,
        Optional<String> secondary,
        Optional<String> tooltip,
        Kind kind,
        boolean matched,
        Optional<MenuTarget> target,
        boolean hidden,
        boolean missing,
        Decoration decoration) {

    enum Kind {
        PINNED_SECTION,
        PINNED,
        ENVIRONMENT,
        FOLDER,
        /** 이전 대화 하나. */
        CONVERSATION,
        /** 대화 줄들 끝의 "더 보기 · N". */
        MORE_CONVERSATIONS,
        /** 실행 중인 대화가 돌리는 서브에이전트 · 백그라운드 명령 하나(#378). 대화 줄 바로 뒤에 놓고 들여 그린다. 읽기 전용. */
        TASK,
        /** 일 줄들 끝의 "그 밖에 N개 실행 중"(#378). */
        MORE_TASKS
    }

    /** 줄 오른쪽에 붙는 것(시안 B, #219). */
    sealed interface Decoration {
        /** 붙는 것 없음. */
        record None() implements Decoration {}

        /** 폴더의 Claude 사용 표시 — 말풍선 + 대화 수(0 이면 말풍선만). 폴더를 접어도 보인다. */
        record ClaudeUse(int conversations) implements Decoration {
            public ClaudeUse {
                if (conversations < 0) {
                    throw new IllegalArgumentException("대화 수는 0 이상이어야 한다: " + conversations);
                }
            }
        }

        /** 환경 · Claude 폴더의 대화를 처음 읽는 중(#387) — 돌거나(애니메이션을 끄면) 글자. */
        record Pending(Loading.Look look) implements Decoration {
            public Pending {
                Objects.requireNonNull(look, "look");
            }
        }

        /** 일 줄(#378) — 종류 표시 · 이름 · 서브에이전트 종류 · 오른쪽 경과 시간(그릴 때 잰다). */
        record Task(RunningTask task) implements Decoration {
            public Task {
                Objects.requireNonNull(task, "task");
            }
        }

        /** 대화 줄의 날짜와 요약 안 검색 강조, 지금 이 앱의 창에서 실행 중인지(줄 앞 초록 점, #322). */
        record Dated(String date, Optional<ConversationText.Highlight> highlight, boolean running)
                implements Decoration {
            public Dated {
                Objects.requireNonNull(date, "date");
                Objects.requireNonNull(highlight, "highlight");
            }
        }
    }

    SidebarItem {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(secondary, "secondary");
        Objects.requireNonNull(tooltip, "tooltip");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(decoration, "decoration");
    }

    /** 붙는 것 없는 줄. */
    SidebarItem(
            NodeKey key,
            String label,
            Optional<String> secondary,
            Optional<String> tooltip,
            Kind kind,
            boolean matched,
            Optional<MenuTarget> target,
            boolean hidden,
            boolean missing) {
        this(key, label, secondary, tooltip, kind, matched, target, hidden, missing, new Decoration.None());
    }

    // JTree 의 기본 글자 · 접근성 이름
    @Override
    public String toString() {
        return label;
    }
}
