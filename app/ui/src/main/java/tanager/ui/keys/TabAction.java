package tanager.ui.keys;

/** 키 · prefix 가 부르는 탭 조작(SDD §8.2, FR-LAY-07, #181). 마우스 경로는 제목 표시줄 탭 막대다. */
public sealed interface TabAction extends KeyAction {

    /** 맨 뒤에 새 탭을 만든다. */
    record New() implements TabAction {}

    /** 오른쪽 탭으로(끝이면 처음으로). */
    record Next() implements TabAction {}

    /** 왼쪽 탭으로(처음이면 끝으로). */
    record Previous() implements TabAction {}

    /**
     * {@code number} 번째 탭으로(1 부터). 1~9 는 Ctrl+1…9, 10 은 prefix {@code 0} 이다.
     *
     * @param number 1 ~ {@value #MAX_NUMBER}
     */
    record Select(int number) implements TabAction {
        /** 키로 고를 수 있는 마지막 번호. */
        public static final int MAX_NUMBER = 10;

        public Select {
            if (number < 1 || number > MAX_NUMBER) {
                throw new IllegalArgumentException("탭 번호는 1 ~ " + MAX_NUMBER + " 이다: " + number);
            }
        }
    }
}
