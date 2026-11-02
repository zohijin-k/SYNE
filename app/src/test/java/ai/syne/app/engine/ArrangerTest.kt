package ai.syne.app.engine

import ai.syne.app.engine.Layer.BASS
import ai.syne.app.engine.Layer.DRUMS
import ai.syne.app.engine.Layer.KEYS
import ai.syne.app.engine.Layer.LEAD
import ai.syne.app.engine.Layer.PAD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArrangerTest {

    @Test fun `속도 구간별 편성`() {
        assertEquals(listOf(PAD), Arranger().onBar(0f, null, parked = false))
        assertEquals(listOf(PAD, BASS, DRUMS), Arranger().onBar(20f, null, parked = false))
        assertEquals(listOf(PAD, BASS, DRUMS, KEYS), Arranger().onBar(40f, null, parked = false))
        assertEquals(listOf(PAD, BASS, DRUMS, KEYS, LEAD), Arranger().onBar(70f, null, parked = false))
    }

    @Test fun `P에서는 속도와 무관하게 패드만`() {
        assertEquals(listOf(PAD), Arranger().onBar(40f, null, parked = true))
    }

    @Test fun `경계 근처 떨림은 히스테리시스로 무시`() {
        val a = Arranger()
        assertEquals(2, a.onBar(31f, null, false).size - 2) // 중속 진입 (KEYS)
        a.onBar(28f, null, false) // 26 이상이면 유지
        assertEquals(2, a.level)
        a.onBar(25f, null, false)
        assertEquals(1, a.level)
    }

    @Test fun `제한속도 초과 시 마디마다 위에서부터 하나씩 제거, 패드는 남김`() {
        val a = Arranger()
        assertEquals(listOf(PAD, BASS, DRUMS, KEYS), a.onBar(66f, 60, false))
        assertEquals(listOf(PAD, BASS, DRUMS), a.onBar(66f, 60, false))
        assertEquals(listOf(PAD, BASS), a.onBar(66f, 60, false))
        assertEquals(listOf(PAD), a.onBar(66f, 60, false))
        assertEquals(listOf(PAD), a.onBar(66f, 60, false)) // 더 빠지지 않음
        // 복귀도 하나씩
        assertEquals(listOf(PAD, BASS), a.onBar(58f, 60, false))
        assertEquals(listOf(PAD, BASS, DRUMS), a.onBar(58f, 60, false))
    }

    @Test fun `과속해도 레이어가 늘지 않는다 (원칙 2)`() {
        val a = Arranger()
        val under = a.onBar(58f, 60, false).size
        repeat(6) { assertTrue(a.onBar(66f, 60, false).size < under) }
    }

    @Test fun `급제동 판정은 0_5초 이상 연속, 한 번 누름에 한 번`() {
        val d = BrakeHoldDetector(0.5f)
        assertFalse(d.update(true, 0.3f))
        assertTrue(d.update(true, 0.25f))
        assertFalse(d.update(true, 1f)) // 계속 밟고 있어도 다시 안 터짐
        assertFalse(d.update(false, 0.1f))
        assertFalse(d.update(true, 0.4f)) // 짧게 밟음
        assertFalse(d.update(false, 0.1f))
    }

    @Test fun `리드는 항상 A 마이너 펜타토닉 안의 음`() {
        val pc = setOf(9, 0, 2, 4, 7) // A C D E G
        for (deg in -10..20) assertTrue(MusicTheory.pentatonicMidi(deg) % 12 in pc)
        assertEquals(69, MusicTheory.pentatonicMidi(5)) // A4
        assertEquals(0, MusicTheory.steeringToDegreeOffset(5f))
        assertEquals(6, MusicTheory.steeringToDegreeOffset(500f))
        assertEquals(-6, MusicTheory.steeringToDegreeOffset(-500f))
    }

    @Test fun `84BPM 16분음표 길이`() {
        assertEquals(7875.0, MusicTheory.samplesPerStep(44_100), 1e-9)
        assertEquals(60.0 / 84 / 4 * 48_000, MusicTheory.samplesPerStep(48_000), 1e-9)
    }
}
