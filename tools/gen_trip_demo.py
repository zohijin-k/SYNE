#!/usr/bin/env python3
"""
SYNE 데모 주행 생성기 → app/src/main/assets/trip_demo.json

약 2분(120초), 10Hz 샘플 주행. 시연에서 각 사운드 반응이 한 번씩 나오도록 구성:
  0~5s    P 정차 (출발 전)
  5~8s    D, 브레이크 밟은 채 대기
  8~22s   부드러운 가속 → 40km/h (도심, 제한 50)
  18~22s  좌측 방향지시등 → 22~29s 좌회전
  29~45s  50km/h 순항 (미세 조향)
  45~53s  일반 감속 → 신호 대기 정차(브레이크, 최대 약 2.6 m/s² → 급제동 아님, '잦아듦')
  58~72s  가속 → 62km/h 순항 (간선, 제한 70 — 고속 LEAD 정상 등장)
  74~80s  76km/h 제한속도 초과 구간 (편성 축소 테스트)
  80~83s  급제동 76 → 25km/h (브레이크 + 최대 약 6 m/s² → SWEEP)
  84~88s  우측 방향지시등 → 88~95s 우회전
  95~108s 40km/h 재가속 (제한 30 구간 진입 → 108~ 감속)
  108~115s 정차, 115s 이후 P (도착)

조향 부호 규약: 양수 = 오른쪽, 음수 = 왼쪽 (deg, 핸들 각도).
실차 SDK의 부호는 Virtual Console로 확인 후 RealSignals에서 맞출 것.

사용: python3 tools/gen_trip_demo.py
"""
import json
import math
import os

HZ = 10
DURATION = 120.0
ARRIVE_T = 115.0  # 이 시각 이후 P
WHEELBASE_M = 2.9
STEER_RATIO = 15.0

# (t, speedKmh) 키프레임. 사이 구간은 smoothstep 보간.
SPEED_KEYS = [
    (0, 0), (8, 0), (22, 40), (26, 25), (29, 30), (34, 50), (45, 50),
    (53, 0), (58, 0), (68, 62), (72, 62), (74, 76), (80, 76), (80.1, 68), (83, 25),
    (88, 20), (95, 20), (102, 40), (106, 40), (108, 30), (115, 0), (120, 0),
]

# (t0, t1, peakDeg): 사인 반파형 조향 이벤트
STEER_EVENTS = [
    (22.0, 29.0, -115.0),  # 좌회전
    (88.0, 95.0, 160.0),   # 우회전
    (60.0, 64.0, 25.0),    # 차선 변경 (오른쪽)
    (64.0, 67.0, -20.0),
]

TURN_SIGNALS = [  # (t0, t1, state)
    (18.0, 25.0, "LEFT"),
    (58.5, 61.0, "RIGHT"),
    (84.0, 92.0, "RIGHT"),
]

BRAKE_SPANS = [
    (5.0, 8.0), (45.0, 58.0), (80.0, 83.0), (106.5, 120.0),
]

SPEED_LIMITS = [  # (t0, limitKmh)
    (0, 50), (55, 70), (84, 50), (103, 30),
]


def smoothstep(x: float) -> float:
    x = max(0.0, min(1.0, x))
    return x * x * (3 - 2 * x)


def speed_at(t: float) -> float:
    for (t0, v0), (t1, v1) in zip(SPEED_KEYS, SPEED_KEYS[1:]):
        if t0 <= t <= t1:
            if t1 - t0 < 0.2:  # 급제동 시작점 같은 계단
                return v1
            return v0 + (v1 - v0) * smoothstep((t - t0) / (t1 - t0))
    return SPEED_KEYS[-1][1]


def steer_at(t: float) -> float:
    s = 0.0
    for t0, t1, peak in STEER_EVENTS:
        if t0 <= t <= t1:
            s += peak * math.sin(math.pi * (t - t0) / (t1 - t0))
    # 순항 중 미세 보정 (사람 손 느낌)
    if 29 <= t <= 45 or 95 <= t <= 106:
        s += 3.0 * math.sin(t * 0.9) + 1.5 * math.sin(t * 2.3)
    return s


def in_spans(t, spans):
    return any(t0 <= t < t1 for t0, t1 in spans)


def turn_at(t: float) -> str:
    for t0, t1, state in TURN_SIGNALS:
        if t0 <= t < t1:
            return state
    return "OFF"


def gear_at(t: float) -> str:
    if t < 5.0 or t >= ARRIVE_T:
        return "P"
    return "D"


def limit_at(t: float) -> int:
    lim = SPEED_LIMITS[0][1]
    for t0, v in SPEED_LIMITS:
        if t >= t0:
            lim = v
    return lim


def main():
    frames = []
    x = y = 0.0
    heading = math.pi / 2  # 북쪽
    n = int(DURATION * HZ)
    dt = 1.0 / HZ
    for i in range(n + 1):
        t = i * dt
        v_kmh = speed_at(t)
        steer = steer_at(t)
        # 자전거 모델로 경로 적분 (커버용 경로 형태)
        v = v_kmh / 3.6
        wheel = math.radians(steer / STEER_RATIO)
        heading -= v / WHEELBASE_M * math.tan(wheel) * dt  # 양수 조향 = 오른쪽 = 시계 방향
        x += v * math.cos(heading) * dt
        y += v * math.sin(heading) * dt
        remain = max(0, int(math.ceil(ARRIVE_T - t)))
        frames.append([
            round(t, 1),
            round(v_kmh, 1),
            round(steer, 1),
            1 if in_spans(t, BRAKE_SPANS) else 0,
            turn_at(t),
            gear_at(t),
            remain,
            limit_at(t),
            round(x, 1),
            round(y, 1),
        ])

    doc = {
        "name": "SYNE demo trip",
        "version": 1,
        "hz": HZ,
        "durationSec": DURATION,
        "steeringSign": "positive=right",
        "fields": ["t", "speedKmh", "steeringDeg", "brake", "turn", "gear",
                   "remainSec", "speedLimitKmh", "xM", "yM"],
        "frames": frames,
    }
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    out = os.path.join(root, "app", "src", "main", "assets", "trip_demo.json")
    with open(out, "w") as f:
        f.write("{\n")
        meta = {k: v for k, v in doc.items() if k != "frames"}
        for k, v in meta.items():
            f.write(f"  {json.dumps(k)}: {json.dumps(v, ensure_ascii=False)},\n")
        f.write('  "frames": [\n')
        f.write(",\n".join("    " + json.dumps(fr, separators=(",", ":")) for fr in frames))
        f.write("\n  ]\n}\n")
    print(f"wrote {out}: {len(frames)} frames, {DURATION}s @ {HZ}Hz")


if __name__ == "__main__":
    main()
