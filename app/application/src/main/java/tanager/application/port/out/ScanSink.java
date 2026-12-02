package tanager.application.port.out;

/** 오래 걸리는 읽기가 찾은 것을 하나씩 넘기는 곳(#330). 읽기를 부른 쪽이 구현한다. */
public interface ScanSink<T> {

    /** 하나 찾았다. 읽는 스레드에서 부른다. */
    void found(T part);

    /** 결과가 필요 없어졌는가 — 읽는 쪽은 파일마다 · 조각마다 보고 참이면 곧 돌아온다. */
    boolean cancelled();
}
