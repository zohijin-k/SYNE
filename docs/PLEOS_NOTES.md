# Pleos Connect 기술 메모 (2026-11-02 확인)

## 에뮬레이터 (Apple Silicon Mac)
1. Android Studio 최신 버전 → Settings > Languages & Frameworks > Android SDK > SDK Update Sites > +
   - Name: Pleos Connect System Image
   - URL(Mac): https://nexus-playground.pleos.ai/repository/raw-releases/connect-avd/2.x/crp-arm64-sys-img.xml
2. SDK Platforms 탭 → Show Package Details → API 34의 Pleos Connect system image 설치 → Android Studio 재시작
3. Device Manager → Create device → Automotive → Pleos Connect v2.1.0 → API 34
   - Advanced: Default boot = Cold, RAM = 4GB
4. Virtual Console(조향·브레이크·기어·속도 조작): 에뮬레이터 2.1.0 이상. 별도 가이드 "Pleos Connect Virtual Console Setup Guide"
   - 다른 참가자 기록: `adb forward tcp:8088 tcp:8088` 후 HTTP로 조작
     예) PUT http://127.0.0.1:8088/vehicle/controls?speed=30&brake=60&steering=25
         PUT http://127.0.0.1:8088/vehicle/gear?gear=Drive
     1초마다 POST /browser/session?client=<id> 하트비트 필요
5. 내비 지도 렌더링 시 에뮬레이터가 죽으면 GPU 모드를 host로.

## SDK 사용 패턴 (Vehicle 2.3.2)
```kotlin
val vehicle = Vehicle(context.applicationContext)
vehicle.initialize()                     // 끝나면 vehicle.release()
vehicle.getSteeringWheel().registerSteeringWheelAngle(object : SteeringWheelAngleListener {
    override fun onSteeringWheelAngleUpdated(angle: Float?) { }
    override fun onFailed(e: Exception) { }
})
vehicle.getBrake().registerBrakePedalStatus(object : BrakePedalStatusListener {
    override fun onBrakePedalStatusUpdated(pressed: Boolean?) { }   // Boolean(밟음 여부)
    override fun onFailed(e: Exception) { }
})
// TurnSignal: getCurrentTurnSignalState / registerTurnSignalState
// 해제는 등록했던 동일 리스너 객체로 unregister 후 release
```
- import: ai.pleos.playground.vehicle.Vehicle, ai.pleos.playground.vehicle.listener.*
- 속도는 SDK가 아니라 AAOS CarPropertyManager VehiclePropertyIds.PERF_VEHICLE_SPEED (m/s)
- 기어: AAOS GEAR_SELECTION (P 전환 = 주행 종료 판단)
- 권한(매니페스트): pleos.car.permission.CAR_DRIVE(조향·브레이크), CAR_SPEED, READ_CAR_STEERING,
  NAVI_ROUTE, NAVI_ROUTE_SEARCH, android.car.permission.CAR_SPEED
- 알려진 버그: Vehicle 2.3.2 좌석 착석값이 반전되어 들어옴(SYNE은 미사용)

## NaviHelper 3.0.5
```kotlin
val helper = NaviHelper(context.applicationContext)
helper.initialize(onConnected = { helper.addListener(listener); helper.getDestinationInfo() }, onFailed = { })
object : NaviHelperEventListener {
    override fun onRouteStarted(info: RouteStartInfo) { info.duration; info.distance }
    override fun onDestinationInfo(info: DestinationInfo) { info.remainTime; info.remainDistance }
    override fun onTBTInfo(infos: List<TBTInfo>) { infos.first().type /*TurnType*/; infos.first().distance }
    override fun onNavigationStatus(status: NavigationStatus) { /* ROUTE_DRIVE 등 */ }
}
```
- import: ai.pleos.playground.navi.helper.NaviHelper, ...navi.helper.listener.NaviHelperEventListener, ...navi.data.*, ...navi.constants.*
- onTBTInfo 목록은 거리순이 아님 → 첫 항목을 다음 회전으로 사용
- onDestinationInfo는 값 변화 시 자동 통지 안 됨 → 안내 중 주기적으로 getDestinationInfo()
- 10/19 릴리즈 변경: 좌표 생성자 (latitude, longitude) 순서, totalDistance/totalTime → remainDistance/remainTime
- 에뮬레이터에서는 차량을 실제 경로 위로 이동시킬 수 없음 → 시연은 ReplaySignals로

## 주행 제한
- 매니페스트 activity에 distractionOptimized=true 메타데이터 선언 시 D/30km/h에서도 가려지지 않음(타 참가자 확인)
- CarUxRestrictionsManager로 제한 상태 감지 → 정차 전용 화면 잠금
- 음악/오디오 카테고리는 주행 중 사용 가능 범위에 포함

## 참고 저장소
- 공식 샘플: https://github.com/Pleos-Playground/pleos-sample-vehicle-app
