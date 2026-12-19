package com.despertar.app

data class Template(val top: Int, val bottom: Int, val ink: Int, val accent: Int,
    val serif: Boolean = true, val center: Boolean = true, val margin: Float = .09f,
    val credit: Boolean = true, val mark: String = "line")

val templates = linkedMapOf(
    "Medianoche" to Template(0x20365A, 0x090F20, 0xFFF8E9, 0xFCD396, mark = "moon"),
    "Amanecer" to Template(0xFFD995, 0xF28F74, 0x381822, 0x812F25, mark = "sun"),
    "Minimalista claro" to Template(0xFAF9F6, 0xFAF9F6, 0x222222, 0x8B5130, false, false, .11f),
    "Minimalista oscuro" to Template(0x181818, 0x181818, 0xF6F4EF, 0xC2CACB, false),
    "Pergamino" to Template(0xF6E8C9, 0xE3C694, 0x392B1F, 0x795229, margin = .12f, mark = "diamond"),
    "Bosque" to Template(0x1E5042, 0x092B26, 0xF3FFF0, 0xB7E3AB, center = false, mark = "diamond"),
    "Carbón" to Template(0x282626, 0x0F0D0D, 0xFFFFFF, 0xFF5656, false, false, .08f, false),
    "Cristal" to Template(0x425577, 0x23515A, 0xFFFFFF, 0xADFAFF, false, mark = "glass"),
    "Personalizada" to Template(0x172031, 0x172031, 0xFFFFFF, 0xFFC277)
)

fun fit(min: Int, max: Int, fits: (Int) -> Boolean): Int {
    var low = min
    var high = max.coerceAtLeast(min)
    while (low < high) {
        val mid = (low + high + 1) / 2
        if (fits(mid)) low = mid else high = mid - 1
    }
    return low
}

fun Design.valid(): Boolean {
    val hex = Regex("[a-fA-F0-9]{6}")
    return template in templates && (accent.isEmpty() || hex.matches(accent)) && hex.matches(background) && hours in 1..24
}
