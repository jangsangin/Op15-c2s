# 핸들 길게 누르기 → 서클투서치 (CtsHandleLongPress)

ColorOS-Assistant-Restore에서 "제스처바(핸들) 길게 누르기 → 서클투서치" 경로만 뽑아낸 LSPosed 모듈입니다.
전원 버튼, 모서리 스와이프, 설정 UI, 런처 훅은 없습니다.

## 하는 일
| 범위 | 내용 |
|---|---|
| system | 프레임워크 Contextual Search 서비스 활성화 (`deviceHasConfigString`, `getContextualSearchPackageName`, `enforcePermission`, `startContextualSearch`) + Google 앱 프리징 제외 |
| com.android.systemui | 핸들 길게 누르기 → `contextual_search` 서비스 호출. OEM 화면 식별 / 小布 / 기본 어시스턴트(제미나이) 호출은 차단 |
| com.google.android.googlequicksearchbox | 기기 모델 위장 (Pixel 11 Pro XL) |

제미나이가 같이 뜨는 문제는 `AssistManager.startAssist(Bundle)` 에서 `invocation_type == 5`(핸들 길게 누르기)를 삼켜서 막습니다.
전원 버튼(6), 모서리(1)는 건드리지 않습니다.

## 빌드 (폰만 있을 때: GitHub Actions)
1. 이 폴더 전체를 새 GitHub 저장소에 올림 (.github 폴더 포함)
2. Actions 탭 → Build → Run workflow
3. 끝나면 Artifacts 의 `CtsHandleLongPress-debug` 에서 APK 다운로드

로컬: JDK 21 + Android SDK(platform 37) 설치 후 `./gradlew :app:assembleDebug`

## 설치
1. 기존 ColorOS-Assistant(AssistRestore) 모듈 **끄기** (같은 제스처를 동시에 가로챔)
2. 이 APK 설치 → LSPosed에서 활성화, 범위 3개 모두 체크 (system / systemui / google)
3. 재부팅

## 로그 (LSPosed 로그, 태그 `CtsHandle`)
- `circle_to_search_triggered` 정상
- `assist_swallowed invocationType=5` 제미나이 호출 차단됨
- `cts_skipped reason=debounce` 한 번의 누름을 중복 실행하지 않음
- `cts_skipped reason=nav_bar_switch_off` 설정에서 핸들 길게 누르기가 꺼져 있음
- `hook_failed` / `hook_candidate_missing` 펌웨어 업데이트로 훅 대상이 바뀜
