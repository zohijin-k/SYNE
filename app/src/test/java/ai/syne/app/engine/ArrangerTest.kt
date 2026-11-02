package ai.syne.app.engine

import ai.syne.app.engine.Layer.BASS
import ai.syne.app.engine.Layer.DRUMS
import ai.syne.app.engine.Layer.KEYS
import ai.syne.app.engine.Layer.MELODY
import ai.syne.app.engine.Layer.PAD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArrangerTest {

    @Test fun `속도 구간별 편성 - 멜로디는 움직이면 항상`() {
        assertEquals(listOf(PAD), Arranger().onBar(0f, null, parked = false))
        assertEquals(listOf(PAD, MELODY, BASS, DRUMS), Arranger().onBar(20f, null, parked = false))
        assertEquals(listOf(PAD, MELODY, BASS, DRUMS, KEYS), Arranger().onBar(40f, null, parked = false))
        assertEquals(listOf(PAD, MELODY, BASS, DRUMS, KEYS), Arranger().onBar(70f, null, parked = false))
    }

    @Test fun `속도는 멜로디 음색만 바꾼다`() {
        fun tone(kmh: Float) = Arranger().also { it.onBar(kmh, null, false) }.melodyTone
        assertEquals(null, tone(0f))
        assertEquals(MelodyTone.PLUCK, tone(10f))
        assertEquals(MelodyTone.KEYS, tone(40f))
        assertEquals(MelodyTone.LEAD, tone(70f))
    }

    @Test fun `P에서는 속도와 무관하게 패드만`() {
        assertEquals(listOf(PAD), Arranger().onBar(40f, null, parked = true))
    }

    @Test fun `경계 근처 떨림은 히스테리시스로 무시`() {
        val a = Arranger()
        a.onBar(31f, null, false)
        assertEquals(2, a.level)
        a.onBar(28f, null, false) // 26 이상이면 유지
        assertEquals(2, a.level)
        a.onBar(25f, null, false)
        assertEquals(1, a.level)
    }

    @Test fun `제한속도 초과 시 위에서부터 하나씩 제거, 멜로디는 마지막, 패드는 남김`() {
        val a = Arranger()
        assertEquals(listOf(PAD, MELODY, BASS, DRUMS), a.onBar(76f, 70, false))
        assertEquals(MelodyTone.PLUCK, a.melodyTone) // 과속 중엔 밝은 lead로 보상하지 않음
        assertEquals(listOf(PAD, MELODY, BASS), a.onBar(76f, 70, false))
        assertEquals(listOf(PAD, MELODY), a.onBar(76f, 70, false))
        assertEquals(listOf(PAD), a.onBar(76f, 70, false))
        assertEquals(listOf(PAD), a.onBar(76f, 70, false))
        assertTrue(a.melodyLine) // 들리지 않아도 선율(노트 로그)은 진행
        // 복귀도 하나씩
        assertEquals(listOf(PAD, MELODY), a.onBar(62f, 70, false))
        assertEquals(listOf(PAD, MELODY, BASS), a.onBar(62f, 70, false))
    }

    @Test fun `과속해도 레이어가 늘지 않는다 (원칙 2)`() {
        val a = Arranger()
        val under = a.onBar(58f, 60, false).size
        repeat(6) { assertTrue(a.onBar(66f, 60, false).size < under) }
    }

    @Test fun `구간 상한은 줄이기만 한다`() {
        assertEquals(listOf(PAD, MELODY, BASS), Arranger().onBar(70f, null, parked = false, maxLayers = 3))
        assertEquals(listOf(PAD), Arranger().onBar(0f, null, parked = false, maxLayers = 5))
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
