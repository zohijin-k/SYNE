# SYNE (사인) — See Your Sound.

**운전하는 동안 차량 신호로 실시간 작곡하고, 도착하면 그 길을 앨범으로 남기는 차량용 앱.**
속도·조향·브레이크·방향지시등·내비 정보가 악기 편성과 멜로디가 되고, 같은 길을 다시 달리면 같은 앨범의 다음 Vol.이 됩니다.

> 현대자동차그룹 차량용 앱 개발 공모전(Pleos App Market) 출품작 · 1인 개발 · 진행 중
> 플랫폼: Pleos Connect (Android Automotive OS 기반)

<p>
  <img src="docs/images/driving.jpg" width="49%" alt="주행 화면" />
  <img src="docs/images/track.jpg" width="49%" alt="트랙 상세" />
</p>

---

## 핵심 기능

### 1. 주행 기반 작곡
실시간 합성 엔진(AudioTrack)이 차량 신호를 받아 곡을 만듭니다. **템포는 84 BPM으로 고정**하고, 편성 변경은 마디 경계에서만 일어납니다.

| 차량 신호 | 음악 반응 |
|---|---|
| 속도 구간 | 편성 · 멜로디 음색 (5~30km/h pluck / 30~55 keys / 55~ 밝은 lead), 로즈 컴핑은 저속에서 은은하게 |
| 조향각 | 멜로디 음정(A 마이너 펜타토닉으로 양자화) · 좌우 패닝 |
| 방향지시등 | 깜빡이 쪽으로 100% 패닝된 하이햇 액센트 |
| 급제동 (브레이크 + 감속 ≥ 2.9 m/s², 0.3초↑) | 즉시 **테이프 스톱**(0.6초 피치 하강) → 무음 → 리버스 심벌 → 다음 마디 첫 박 **테이프 스핀업**으로 전체 재진입 |
| 신호 정차 / 출발 | 정지 순간 드럼·베이스가 빠지고 패드가 숨 쉬듯 + 리버브 꼬리 / 5km/h를 넘으면 킥 한 방과 함께 재시작 |
| 부드러운 주행 30초 유지 | 패드에 7th·9th 화음 추가 |
| 내비 남은 시간 | 도착에 맞춰 곡 구조 배분 (없으면 시간 기반 구조) |
| 기어 P | 4마디 엔딩 → 2초 리버브 꼬리 페이드 → 기록 저장, 새 트랙 화면이 바로 열림 |

전체에 Lo-fi 질감(LP 크랙클, 테이프 워블, 9kHz 하이컷)이 깔린다. 반응은 오프라인 렌더 테스트로 수치 검증한다(급제동 1초 내 −66dB, 정차 시 저역 −11dB 등).

### 2. 과속하면 곡이 낡는다 — 과속은 절대 보상하지 않는다
속도는 템포가 아니라 **편성에만** 반영됩니다. 제한속도를 넘는 즉시 0.5초에 걸쳐 곡이 '낡은 테이프'처럼 변합니다: 로우패스로 먹먹해지고, 테이프 워블이 ±0.3% → ±2%로 커지고, LP 크랙클이 +12dB, 멜로디는 빠집니다. 편성은 실제 속도가 아니라 **제한속도 기준**으로 계산해 더 빨리 달려도 더 풍성해지지 않습니다. 제한속도 아래로 오면 1마디에 걸쳐 원래대로 돌아옵니다.

### 3. 코스 앨범
출발·도착 지점을 **반경 300m로 클러스터링**해 코스 키를 만들고, 같은 코스의 주행은 같은 앨범의 Vol.1, Vol.2…로 쌓입니다. 50km 이상 주행은 '여행 앨범'으로 분류되고, 장르는 태그로 저장되어 장르별 자동 플레이리스트가 됩니다.
**좌표는 앱 내부 DB에서만 쓰이고, 화면·로그·외부로는 코스 이름만 나갑니다.**

### 4. 경로 커버
1초 단위 주행 기록(속도 × 조향 → 진행 방향 적분)으로 경로의 '모양'만 재구성해 1024×1024 커버를 그립니다. 선 굵기 = 속도, 색 = 부드러움(코랄 → 민트), 배경 톤 = 출발 시간대. 실제 좌표를 쓰지 않아 커버에는 위치 정보가 없습니다.

<p>
  <img src="docs/images/cover_course_a.jpg" width="32%" alt="코스 A 커버" />
  <img src="docs/images/cover_course_b.jpg" width="32%" alt="코스 B 커버" />
</p>

### 5. 운전 중 안전 설계
- 주행 중(P 이외)에는 주행 화면으로 강제 전환: **주행 데이터로 그린 파동 정지 그래픽**(줄 수 = 활성 레이어, 노란 줄 밝기 = 부드러움, 굴곡 = 최근 멜로디)을 4초마다 다시 그리고, 글자는 오른쪽 아래 '코스 앨범 Vol.n · 장르' 한 줄뿐. 애니메이션·버튼·속도·진행바 없음
- 방향지시등 시 시스템 사각지대 카메라 팝업이 뜨는 **왼쪽 상단 45% × 35% 영역은 비워 둠**
- 내비 음성 안내 재생을 감지해 음악을 자동 덕킹
- 차량 데이터는 `checkXxxCapabilities`로 지원 여부 확인 후 사용, 실패 시 Replay로 자동 전환

## 스크린샷

| 정차: 장르 선택 | 보관함: 코스 앨범 |
|---|---|
| ![홈](docs/images/home.jpg) | ![보관함](docs/images/library.jpg) |
| **앨범: 같은 코스의 Vol.n** | **주행 화면 (파동 정지 그래픽, 무터치)** |
| ![앨범](docs/images/album.jpg) | ![주행](docs/images/driving.jpg) |

> 화면은 Pleos Connect 에뮬레이터에서 데모 주행(Replay)으로 캡처했습니다. 지명은 데모용 가상 데이터입니다.

콘셉트 이미지와 실제 주행 화면 — 주행 중에는 운전자 주의 분산 기준이 우선이라 속도·버튼·진행바를 모두 뺐습니다.

![콘셉트 vs 주행 화면](docs/images/concept_vs_driving.jpg)

## 기술 스택

- **Kotlin**, Jetpack **Compose**(Material 3, 디자인 토큰 `ui/theme/SyneTheme.kt`), Coroutines/Flow — minSdk 28, targetSdk 35, JDK 17, AGP 8.13
- **Pleos Connect SDK**: Vehicle 2.3.2(조향·브레이크·방향지시등), NaviHelper 3.0.5(남은 시간·목적지·제한속도·현재 위치)
- **AAOS CarPropertyManager**: 속도(PERF_VEHICLE_SPEED), 기어(GEAR_SELECTION)
- **오디오**: AudioTrack float 스트림 실시간 합성(웨이브테이블·polyBLEP 오실레이터, TPT SVF 필터), 포그라운드 서비스, MediaCodec AAC 인코딩
- **저장**: Room(+KSP, AutoMigration), Canvas 커버 렌더링
- **테스트**: JUnit — 편성 규칙, 급제동/부드러움 판정, 곡 구조, 코스 클러스터링, 엔진 전체 오프라인 렌더 (33개)

## 구조

```
signals/   VehicleSignals 인터페이스 ← RealSignals(SDK·CarProperty) / ReplaySignals(assets JSON)
           SignalHub: 실차 우선, 실패 시 Replay 자동 전환
engine/    DriveState(가감속·급제동·부드러움) → SongPlanner(곡 구조) → Arranger(편성)
           → Renderer(시퀀서·믹서) → SoundEngine(AudioTrack 오디오 스레드) → TripRecorder
library/   Room: Trip · 1초 샘플 · 멜로디 노트 · Place(300m 클러스터) · Album(코스) · Tag(장르)
cover/     CoverRenderer: 1초 샘플 → 경로 형태 → PNG
service/   PlaybackService: 포그라운드 재생, 오디오 포커스·내비 안내 덕킹
ui/        정차 화면(홈·보관함·앨범·트랙) / 주행 화면 / 개발자 메뉴(디버그)
tools/     gen_trip_demo.py: 데모 주행(코스 A·B) 생성기
design/    React 디자인 시안(앱 빌드와 무관)
```

오디오 스레드가 1024프레임 블록마다 신호의 최신값(`StateFlow.value`)을 읽어 분석 → 작곡 → 합성 → 기록을 한 번에 처리합니다. 별도 폴링·수집 코루틴이 없어 CPU가 일정합니다(release 빌드 기준 오디오 스레드 약 3%/코어).

## 실행 방법

### 1. 준비
- Android Studio(최신) · JDK 17 · Android SDK Platform 35
- **Pleos SDK는 저장소에 포함되어 있지 않습니다.** 빌드 시 Gradle이 Pleos 공개 Maven 저장소에서 내려받습니다(`settings.gradle.kts`):
  ```kotlin
  maven { url = uri("https://nexus-playground.pleos.ai/repository/maven-releases/") }
  // ai.pleos.playground:Vehicle:2.3.2, ai.pleos.playground:NaviHelper:3.0.5
  ```
  SDK 이용 조건은 [Pleos Playground](https://github.com/Pleos-Playground/pleos-sample-vehicle-app) 안내를 따르세요.

### 2. Pleos Connect 에뮬레이터 (Apple Silicon 기준)
1. Android Studio → Settings → Android SDK → **SDK Update Sites**에 추가
   `https://nexus-playground.pleos.ai/repository/raw-releases/connect-avd/2.x/crp-arm64-sys-img.xml`
2. SDK Platforms → Show Package Details → API 34의 **Pleos Connect system image** 설치
3. Device Manager → Automotive → **Pleos Connect v2.1.0** (API 34, RAM 4GB, Cold boot)
4. 확인: `adb shell getprop ro.build.fingerprint`가 `Pleos/crp_avd_arm64/...`로 시작해야 합니다.
   (일반 AAOS 이미지에서는 Pleos SDK 채널이 권한 오류로 FAILED가 되고 Replay로 동작합니다.)

자세한 메모: [docs/PLEOS_NOTES.md](docs/PLEOS_NOTES.md)

### 3. 빌드·설치
```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest        # 단위 테스트
./gradlew assembleBench            # 성능 측정용(release 최적화 + 디버그 서명)
```

### 4. 데모 주행(Replay)
1. 홈에서 **SYNE 로고를 길게 누르기** → 개발자 메뉴
2. `REPLAY` 선택 → 코스 `A`(집→사무실, 급제동·과속 포함) 또는 `B`(차분한 주행)
3. `재생` → ←로 홈 복귀 → 약 2분 주행이 곡이 되고, 도착(P) 후 엔딩 4마디 뒤 보관함에 저장

실차 신호를 쓰려면 개발자 메뉴에서 `AUTO`/`REAL`을 고르고 Virtual Console로 조작합니다(`docs/PLEOS_NOTES.md` 참고).

## 서드파티 구성요소

서드파티 바이너리·오디오·이미지는 포함되어 있지 않습니다(폰트 2종만 OFL로 번들). 드럼을 포함한 모든 소리는 코드로 합성하고, 커버·파동 그래픽·아이콘도 직접 그립니다. 한글은 차량 시스템 기본 폰트를 씁니다.

| 구성요소 | 포함 방식 | 라이선스 |
|---|---|---|
| Pleos Vehicle / NaviHelper SDK | 빌드 시 Maven 다운로드(미포함) | Pleos 이용 조건 |
| AndroidX, Jetpack Compose, Room, Kotlin Coroutines | 빌드 시 Maven 다운로드 | Apache-2.0 |
| Gradle Wrapper (`gradle/wrapper/gradle-wrapper.jar`) | 포함 | Apache-2.0 |
| 앱 폰트 Manrope · DM Mono (`res/font`) | 포함(전문: `assets/licenses/`) | SIL OFL 1.1 |
| `design/` 시안의 Google Fonts(DM Mono·Manrope·Noto Sans KR) | URL 참조(미포함) | SIL OFL 1.1 |
| `design/` 시안의 React · lucide-react 아이콘 | import 참조(미포함) | MIT · ISC |

`assets/drums/*.wav`를 넣으면 합성 드럼 대신 사용합니다(넣을 경우 CC0 등 재배포 가능한 샘플만).

## 로드맵
- P1: 멜로디 노트 로그 → 서버(MusicGen-melody)로 장르별 1분 완성곡, 경로 스케치 기반 AI 커버(정차 후에만 호출, 정규화된 경로 형태만 전송)
- 장르 팩 추가(City Pop · Ambient), 내비 회전 안내 기반 곡 전환

## License

Copyright (c) 2026 조이진. All Rights Reserved.

이 저장소의 코드·문서·`design/` 시안·앱이 생성한 커버 이미지를 포함한 모든 자료는 **열람 목적으로만** 공개되며, 서면 허락 없이 복제·수정·배포·상업적 이용을 금지합니다. GitHub 약관에 따른 열람과 fork는 예외입니다. 서드파티 라이브러리·SDK·폰트 등은 각자의 라이선스를 따릅니다.

All materials in this repository — code, docs, the `design/` mockups, and app-generated cover images — are published **for viewing only**. Copying, modification, distribution, or commercial use without prior written permission is prohibited. Viewing and forking as permitted by the GitHub Terms of Service are excepted. Third-party libraries, SDKs, and fonts remain under their own licenses.

전문 / Full text: [LICENSE](LICENSE)
