package tanager.application.port.out;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.ShellEnvironment;

/**
 * {@link ProgramRunner} 의 수작업 Fake(#392). 스레드 안전. (환경, 프로그램)마다 {@link #answer} 로 정한 출력을 돌려주고, 정하지 않은 것은 실패(empty)다.
 * 받은 호출을 {@link #calls()} 에 기록한다.
 */
public final class ScriptedProgramRunner implements ProgramRunner {
    private final Map<Key, String> answers = new HashMap<>();
    private final List<Call> calls = new ArrayList<>();

    /** 받은 호출 하나. */
    public record Call(ShellEnvironment env, Program program, List<String> args, Duration timeout) {
        public Call {
            args = List.copyOf(args);
        }
    }

    private record Key(ShellEnvironment env, Program program) {}

    /** {@code env} 에서 {@code program} 을 돌리면 {@code output} 을 표준 출력으로 돌려준다. */
    public synchronized ScriptedProgramRunner answer(ShellEnvironment env, Program program, String output) {
        answers.put(new Key(Objects.requireNonNull(env, "env"), Objects.requireNonNull(program, "program")), output);
        return this;
    }

    @Override
    public synchronized Optional<String> output(
            ShellEnvironment env, Program program, List<String> args, Duration timeout) {
        calls.add(new Call(env, program, args, timeout));
        return Optional.ofNullable(answers.get(new Key(env, program)));
    }

    /** 받은 호출(받은 순서). */
    public synchronized List<Call> calls() {
        return List.copyOf(calls);
    }
}
