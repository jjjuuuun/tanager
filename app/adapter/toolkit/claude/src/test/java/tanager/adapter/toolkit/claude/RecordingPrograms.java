package tanager.adapter.toolkit.claude;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import tanager.application.port.out.ProgramRunner;
import tanager.domain.history.ShellEnvironment;

/** {@link ProgramRunner} 의 수작업 Fake(#392). (환경, 프로그램)마다 정한 출력을 돌려주고 받은 호출을 기록한다. 정하지 않은 것은 실패(empty). */
final class RecordingPrograms implements ProgramRunner {
    private final Map<List<Object>, String> answers = new HashMap<>();
    private final List<Call> calls = new ArrayList<>();

    /** 받은 호출 하나. */
    record Call(ShellEnvironment env, Program program, List<String> args, Duration timeout) {}

    RecordingPrograms answer(ShellEnvironment env, Program program, String output) {
        answers.put(List.of(env, program), output);
        return this;
    }

    @Override
    public Optional<String> output(ShellEnvironment env, Program program, List<String> args, Duration timeout) {
        calls.add(new Call(env, program, List.copyOf(args), timeout));
        return Optional.ofNullable(answers.get(List.of(env, program)));
    }

    List<Call> calls() {
        return List.copyOf(calls);
    }
}
