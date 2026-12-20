package com.bendaai.babysentry

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
