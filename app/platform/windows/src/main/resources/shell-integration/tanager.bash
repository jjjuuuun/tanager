# Tanager 셸 통합 (WSL bash · Git Bash). `bash --rcfile <이 파일> -i` 로 읽힌다(ADR-0003 · 0014).
# 프롬프트마다 현재 경로를 알린다: WSL 은 OSC 7, Git Bash(MSYS)는 Windows 경로를 OSC 9;9 로. 사용자 설정과 프롬프트 훅은 덮어쓰지 않는다.
# 둘은 OSTYPE 으로 가른다 — Git Bash 의 값은 Git 판마다 다르므로(msys · 그 밖) linux 가 아니면 Git Bash 다.
# 줄바꿈은 LF 만 — CR 이 섞이면 bash 가 $'\r' 오류로 죽는다.

# --rcfile 은 -l 과 함께 쓸 수 없어 로그인 셸 설정이 읽히지 않는다(#55).
# 그래서 bash 로그인 셸 순서를 흉내 낸다: /etc/profile → ~/.bash_profile | ~/.bash_login | ~/.profile
# 중 처음 있는 것. 셋 다 없으면 ~/.bashrc (보통 ~/.profile 이 ~/.bashrc 를 읽으므로 두 번 읽지 않게).
# /etc/bash.bashrc 가 있는 배포판(Debian · Ubuntu · Arch)의 bash 는 --rcfile 을 줘도 그것을 먼저 읽고,
# /etc/profile 은 PS1 이 있으면 그것을 또 읽는다(sudo 안내가 두 번 나온다). 그런 배포판에서만 /etc/profile 을
# 읽는 동안 PS1 을 비운다. Fedora 계열의 /etc/bashrc 는 PS1 을 보고 대화형 설정을 정하므로 건드리지 않는다.
if [ -z "${__tanager_profile_loaded-}" ]; then
  __tanager_profile_loaded=1
  if [[ $OSTYPE != linux* ]]; then
    # Git Bash: 기동 명령이 준 값을 지워 /etc/profile 이 /etc/bash.bashrc 를 읽게 한다. 프로필을 읽는 동안만
    # `shopt -q login_shell` 이 참이라고 답한다 — Git 의 bash.bashrc 와 사용자 프로필이 로그인 셸일 때와 같은 길로 간다
    unset CYG_SYS_BASHRC
    shopt() {
      [[ $# == 2 && $1 == -q && $2 == login_shell ]] && return 0
      builtin shopt "$@"
    }
  fi
  if [ -r /etc/profile ]; then
    if [ -f /etc/bash.bashrc ]; then
      if [ "${PS1+set}" ]; then __tanager_ps1=$PS1; else unset __tanager_ps1; fi
      PS1=
      . /etc/profile
      # /etc/profile 이 PS1 을 새로 정했으면 그 값을 둔다. 비어 있을 때만 원래대로(unset 이면 unset) 돌린다
      if [ -z "${PS1-}" ]; then
        if [ "${__tanager_ps1+set}" ]; then PS1=$__tanager_ps1; else unset PS1; fi
      fi
      unset __tanager_ps1
      # 비운 PS1 때문에 /etc/profile.d/bash_completion.sh 도 건너뛰었다 — 로그인 셸처럼 completion 을 불러온다
      if [ -z "${BASH_COMPLETION_VERSINFO-}" ] && [ -r /etc/profile.d/bash_completion.sh ]; then
        . /etc/profile.d/bash_completion.sh
      fi
    else
      . /etc/profile
    fi
  fi
  if [ -r ~/.bash_profile ]; then
    . ~/.bash_profile
  elif [ -r ~/.bash_login ]; then
    . ~/.bash_login
  elif [ -r ~/.profile ]; then
    . ~/.profile
  elif [ -r ~/.bashrc ]; then
    . ~/.bashrc
  fi
  [[ $OSTYPE != linux* ]] && unset -f shopt
fi

if [[ $OSTYPE != linux* ]]; then
# /c/… 를 글자로 바꾸지 않고 MSYS 에게 묻는다 — /tmp · /usr · 바뀐 마운트도 맞다. $(…) 는 MSYS 에서 비싸므로(fork)
# 폴더가 바뀌었을 때만 부른다
__tanager_report() {
  if [[ $PWD != "${__tanager_pwd-}" ]]; then
    __tanager_pwd=$PWD
    __tanager_win=$(builtin pwd -W 2>/dev/null)
    __tanager_win=${__tanager_win//\//\\}
  fi
  [[ -n $__tanager_win ]] && printf '\e]9;9;%s\e\\' "$__tanager_win"
}
else
__tanager_report() {
  local LC_ALL=C
  # LC_ALL=C 덕분에 ${p:i:1} 이 바이트 단위다 — 빼면 한글이 %D55C 처럼 코드 포인트로 나간다(M0 에서 재현)
  local p=$PWD out= c i
  for (( i = 0; i < ${#p}; i++ )); do
    c=${p:i:1}
    case $c in
      [a-zA-Z0-9/._~-]) out+=$c ;;
      *) printf -v c '%%%02X' "'$c"; out+=$c ;;
    esac
  done
  printf '\e]7;file://%s%s\e\\' "$HOSTNAME" "$out"
}
fi

# 다른 훅(starship 등)과 PS1 이 직전 명령의 $? 를 그대로 보도록 받은 값을 돌려준다
__tanager_prompt() {
  local status=$?
  __tanager_report
  return "$status"
}

# bash 5.1+ 의 배열 PROMPT_COMMAND 는 원소를 더하고, 문자열이면 앞에 붙인다. 이미 있으면 두 번 넣지 않는다.
# 사용자가 PROMPT_COMMAND 를 export 해 두면 중첩 bash 가 훅 이름만 물려받는다 — 함수도 함께 export 해
# 자식의 프롬프트마다 "__tanager_prompt: command not found" 가 뜨지 않게 한다(자식도 경로를 알린다).
__tanager_install_hook() {
  local entry decl flags
  decl=$(declare -p PROMPT_COMMAND 2>/dev/null)
  flags=${decl#declare -}
  flags=${flags%% *}
  if [[ $flags == *a* ]]; then
    for entry in "${PROMPT_COMMAND[@]}"; do
      [[ $entry == *__tanager_prompt* ]] && return 0
    done
    PROMPT_COMMAND+=(__tanager_prompt)
  elif [[ ${PROMPT_COMMAND-} != *__tanager_prompt* ]]; then
    PROMPT_COMMAND="__tanager_prompt${PROMPT_COMMAND:+;$PROMPT_COMMAND}"
  fi
  if [[ $flags == *x* ]]; then
    export -f __tanager_prompt __tanager_report
  fi
}
__tanager_install_hook
unset -f __tanager_install_hook
