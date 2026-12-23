package com.phonepulse.monitor.data.model

data class TungstenScienceFact(
    val title: String,
    val detail: String,
    val metricBadge: String
)

object TungstenFacts {

    val all: List<TungstenScienceFact> = listOf(
        TungstenScienceFact(
            title = "Highest Metal Melting Point",
            detail = "Pure tungsten melts at 3,422 °C (6,192 °F) and boils at 5,930 °C — hotter than the surface of many stars.",
            metricBadge = "3,422 °C"
        ),
        TungstenScienceFact(
            title = "Why Symbol 'W' (Wolfram)?",
            detail = "In 16th-century Saxony, tin smelters called the heavy ore 'wolfsrahm' (wolf's foam) because it seemed to devour tin during smelting.",
            metricBadge = "Z = 74 • W"
        ),
        TungstenScienceFact(
            title = "Literally 'Heavy Stone'",
            detail = "Swedish chemist Carl Wilhelm Scheele isolated tungstic acid in 1781 from scheelite — in Swedish, 'tung sten' means heavy stone.",
            metricBadge = "183.84 u"
        ),
        TungstenScienceFact(
            title = "Dense as Pure Gold",
            detail = "At 19.25 g/cm³, a coffee mug filled with solid tungsten weighs over 6 kg — nearly matching pure 24k gold (19.32 g/cm³).",
            metricBadge = "19.25 g/cm³"
        ),
        TungstenScienceFact(
            title = "Inside Smartphone Haptics",
            detail = "Modern phones use dense tungsten-alloy counterweights inside tiny linear vibration motors to deliver crisp, snappy haptic clicks.",
            metricBadge = "Haptics"
        ),
        TungstenScienceFact(
            title = "Incandescent Solar Glow",
            detail = "Bulb filaments reach ~2,800 K (over 2,500 °C) inside argon/nitrogen gas, emitting warm light without liquefying.",
            metricBadge = "2,800 K"
        ),
        TungstenScienceFact(
            title = "Near-Diamond Hardness",
            detail = "Tungsten Carbide (WC) scores 9 to 9.5 on the Mohs scale — second only to diamond — making it essential for drills and aerospace.",
            metricBadge = "9.5 Mohs"
        ),
        TungstenScienceFact(
            title = "Fusion Reactor Armor",
            detail = "Tokamak fusion reactors line their divertor plates with tungsten to survive plasma exhaust heat fluxes exceeding 10 MW/m².",
            metricBadge = "10+ MW/m²"
        ),
        TungstenScienceFact(
            title = "Ultra-Low Thermal Expansion",
            detail = "Tungsten expands at just 4.5 µm/m·K when heated — matching borosilicate glass for vacuum-tight scientific seals.",
            metricBadge = "4.5 µm/m·K"
        ),
        TungstenScienceFact(
            title = "Medical X-Ray Targets",
            detail = "Hospital X-ray tubes slam high-speed electrons into rotating tungsten anodes because Z = 74 produces sharp X-rays cleanly.",
            metricBadge = "X-Ray Anode"
        ),
        TungstenScienceFact(
            title = "Deep-Sea Vent Biology",
            detail = "Tungsten is the heaviest known element essential to life: hyperthermophilic archaea at 100 °C ocean vents need W-enzymes to survive.",
            metricBadge = "Bio-Metal"
        ),
        TungstenScienceFact(
            title = "Extreme Cryo Superconductor",
            detail = "Cooled down to 0.0154 Kelvin (15.4 millikelvin), ultra-pure tungsten turns into a Type-I superconductor with zero electrical resistance.",
            metricBadge = "15.4 mK"
        )
    )

    fun matchesEasterEggQuery(query: String): Boolean {
        val q = query.trim().lowercase()
        return q == "74" || q == "w" || q.contains("tungsten") || q.contains("wolfram") || q.contains("3422")
    }
}
