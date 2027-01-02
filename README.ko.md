[English](README.md) | [한국어](README.ko.md)

# HANTER for Android

HANTER(한털)는 **Tailscale 연결**과 **tmux 환경**에서만 사용하도록 설계된 Android용 SSH/SFTP 터미널 워크스페이스입니다. 이 저장소에는 버전 **1.1.46** (`versionCode 52`) 소스가 포함되어 있습니다.

## 주요 기능

- SSH/SFTP 호스트 저장 및 재사용 가능한 터미널 스니펫 관리
- 2열 호스트 선택 화면에서 여는 다중 터미널 탭 및 SFTP 탭
- UTF-8, 동아시아 전각 문자, 이모지, 256/트루컬러, 마우스 리포팅, 텍스트 선택, 클립보드 및 소프트키 행을 지원하는 터미널 에뮬레이터
- SSH 비밀번호 인증, 호스트 키 고정(TOFU), 키 교환 및 Ed25519 지원
- SFTP 파일 탐색, 전송, 텍스트/마크다운 편집 및 이미지/동영상 미리보기
- 터치 친화적 tmux 제어 및 tmux 패널 레이아웃 복원
- Antigravity·Claude Code 작업 완료, 입력 대기, 오류에 대한 Android 알림
- 한국어 / 영어 UI 지원

## 에이전트 알림

tmux 스니펫으로 연결하면 HANTER가 `allow-passthrough`와 `AGY_CLI_OSC7501=on`을 자동으로 설정하고, tmux가 그대로 소비하는 OSC 7501도 받을 수 있도록 pane 출력을 보조 채널로 읽습니다. tmux 3.8 이하에서는 이 보조 채널이 Antigravity의 원시 상태 보고를 전달합니다.

- **Antigravity CLI:** `blocked`, `done`, `error`만 알림으로 표시하며, OSC 7501의 `kind`와 `msg`(base64)에 사유가 있으면 함께 표시합니다.
- **Claude Code:** [Claude hook 도우미](tools/hanter-claude-hook.py)를 `PermissionRequest`, `Notification`, `PreCompact`, `Stop`에 등록하세요. 권한 요청의 도구·명령, 알림 메시지, 압축 유형, 완료 응답의 마지막 메시지를 OSC 777 알림으로 전달합니다. `tools/claude-hooks-example.json`의 절대 경로를 실제 위치로 바꿔 `~/.claude/settings.json` 또는 프로젝트의 `.claude/settings.json`에 병합하면 됩니다. 이 저장소가 tmux 설정을 대신하므로 별도의 `allow-passthrough` 설정은 필요 없습니다.

알림은 `에이전트 작업 알림` 채널에 표시되며, 알림을 탭하면 해당 SSH 탭으로 돌아갑니다. Android 13 이상에서는 알림 권한을 허용해야 합니다.

## 요구 사항

- JDK 17
- Android SDK (platform `37`, build-tools `37.0.0`)
- Android API 26 이상 기기 또는 에뮬레이터
- 최초 의존성 다운로드를 위한 인터넷 연결 (또는 사전 구성된 Gradle 캐시)

## 빌드

Gradle 래퍼가 포함되어 있습니다.

```shell
./gradlew assembleDebug
./gradlew assembleRelease bundleRelease
```

Windows 환경:

```powershell
.\gradlew.bat assembleDebug
```

릴리스 서명 정보가 없으면 릴리스 산출물은 미서명(unsigned) 상태로 생성되며 Google Play Console 업로드에는 사용할 수 없습니다.

## 릴리스 서명

키스토어 파일과 비밀번호는 절대 저장소에 커밋하지 마세요. 사용자 Gradle 프로퍼티(`~/.gradle/gradle.properties`) 또는 환경변수로 설정합니다.

- `HANTER_UPLOAD_STORE_FILE`
- `HANTER_UPLOAD_STORE_PASSWORD`
- `HANTER_UPLOAD_KEY_ALIAS`
- `HANTER_UPLOAD_KEY_PASSWORD`

업로드 키스토어는 오프라인 백업을 권장합니다.

## 테스트

```shell
./gradlew testDebugUnitTest
```

일부 통합 테스트는 이 저장소에 포함되지 않은 외부 로컬 SSH/SFTP 테스트 서버 픽스처를 사용합니다(서버 미실행 시 자동 건너뜀). Android 계측 UI 테스트는 연결된 에뮬레이터 또는 실기기가 필요합니다.

## 개인정보 및 보안

- 호스트, 스니펫, 설정은 기기 내부에만 저장됩니다.
- 비밀번호는 Android Keystore 기반 AES-256-GCM 키로 암호화됩니다.
- SSH 호스트 키는 최초 연결 시 고정(TOFU)되며, 이후 키가 변경되면 연결을 거부합니다.
- 앱에 분석·광고·오류 수집 SDK가 포함되어 있지 않습니다.
- 앱 내 개인정보 처리방침은 `app/src/main/res/raw/`에 있습니다.

이슈나 PR에 실제 호스트명, 사용자명, 비공개 세션 스크린샷, 자격 증명 또는 서명 키를 공개하지 마세요.

## 라이선스

- 본 저장소의 소스코드는 [Apache License 2.0](LICENSE)으로 배포됩니다.
- 서드파티 의존성 및 라이선스 고지(`AndroidX`, `Jetpack Compose`, `mwiede/jsch`, `BouncyCastle`, `eddsa`, `Markwon`, `JUnit`, `Robolectric`)는 [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md)에 정리되어 있습니다.
