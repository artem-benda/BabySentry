package com.bendaai.babysentry.domain.sleep

enum class SleepAction(val label: String) {
    PAUSE("Пауза"), RESUME("Снова спит"), WAKE("Проснулся"), FINISH("Завершить сон");

    fun applyTo(event: Event, time: Long): Event = when (this) {
        PAUSE -> event.copy(pauses = event.pauses + Pause(time))
        RESUME -> event.copy(pauses = event.pauses.map { if (it.end == null) it.copy(end = time) else it })
        WAKE -> event.copy(end = time)
        FINISH -> event.copy(end = time, pauses = event.pauses.filter { it.end != null })
    }
}
