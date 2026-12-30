package com.bendaai.babysentry.domain.sleep

import com.bendaai.babysentry.Strings

// These values are persisted in existing diaries and must stay independent of the UI language.
object VolumeUnit {
    const val ML = "мл"
    const val GRAM = "г"

    fun label(code: String) = when (code) {
        ML -> Strings.milliliters
        GRAM -> Strings.grams
        else -> code
    }
}

object FeedSide {
    const val LEFT = "Левая"
    const val RIGHT = "Правая"
    const val BOTH = "Обе"

    fun label(code: String) = when (code) {
        LEFT -> Strings.left
        RIGHT -> Strings.right
        BOTH -> Strings.bothSides
        else -> code
    }
}
