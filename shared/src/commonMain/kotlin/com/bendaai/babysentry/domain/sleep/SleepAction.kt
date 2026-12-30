package com.bendaai.babysentry.domain.sleep

import com.bendaai.babysentry.Strings

enum class SleepAction(private val text: () -> String) {
    PAUSE({ Strings.pause }), RESUME({ Strings.backAsleep }), WAKE({ Strings.wokeUp }), FINISH({ Strings.endSleep });

    val label: String get() = text()

    fun applyTo(event: Event, time: Long): Event = when (this) {
        PAUSE -> event.copy(pauses = event.pauses + Pause(time))
        RESUME -> event.copy(pauses = event.pauses.map { if (it.end == null) it.copy(end = time) else it })
        WAKE -> event.copy(end = time)
        FINISH -> event.copy(end = time, pauses = event.pauses.filter { it.end != null })
    }
}
