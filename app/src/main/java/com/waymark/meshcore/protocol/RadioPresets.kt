package com.waymark.meshcore.protocol

data class RadioPreset(
    val id: String,
    val region: String,
    val name: String,
    val freqMhz: Double,
    val bwKhz: Double,
    val sf: Int,
    val cr: Int,
    val pathHashMode: Int? = null
)

object RadioPresets {
    val all: List<RadioPreset> = listOf(
        // US / Canada (902-928 MHz)
        RadioPreset("us_narrow", "US / Canada", "USA/Canada (Narrow)", 910.525, 62.5, 7, 5),
        RadioPreset("us_standard", "US / Canada", "USA/Canada (Standard)", 906.875, 250.0, 11, 5),
        RadioPreset("us_fast", "US / Canada", "USA/Canada (Fast)", 910.525, 125.0, 7, 5),
        RadioPreset("us_long", "US / Canada", "USA/Canada (Long Range)", 906.875, 62.5, 10, 8),
        RadioPreset("us_pnw", "US / Canada", "Pacific NW", 910.525, 62.5, 7, 5),
        RadioPreset("us_bay", "US / Canada", "SF Bay Area", 910.525, 62.5, 7, 5),
        RadioPreset("us_socal", "US / Canada", "Southern California", 910.525, 62.5, 7, 5),
        RadioPreset("us_ne", "US / Canada", "Northeast US", 910.525, 62.5, 7, 5),
        RadioPreset("ca_alberta", "US / Canada", "Alberta / BC", 910.525, 62.5, 7, 5),

        // Europe / UK (868 / 433 MHz)
        RadioPreset("eu_narrow", "Europe / UK", "EU/UK (Narrow)", 869.618, 62.5, 8, 8),
        RadioPreset("eu_standard", "Europe / UK", "EU/UK (Standard)", 869.525, 250.0, 11, 5),
        RadioPreset("eu_long", "Europe / UK", "EU/UK (Long Range)", 869.525, 62.5, 10, 8),
        RadioPreset("eu_433", "Europe / UK", "EU 433 MHz", 433.650, 62.5, 9, 7),
        RadioPreset("uk_868", "Europe / UK", "UK 868 MHz", 869.618, 62.5, 8, 8),
        RadioPreset("de_868", "Europe / UK", "Germany / DACH", 869.618, 62.5, 8, 8),
        RadioPreset("fr_868", "Europe / UK", "France", 869.618, 62.5, 8, 8),
        RadioPreset("nordic_868", "Europe / UK", "Nordic", 869.525, 125.0, 9, 6),

        // Australia / New Zealand
        RadioPreset("au_915", "Australia / NZ", "Australia (915 MHz)", 915.800, 250.0, 10, 5),
        RadioPreset("au_narrow", "Australia / NZ", "Australia (Narrow)", 916.575, 62.5, 7, 5),
        RadioPreset("nz_915", "Australia / NZ", "New Zealand (915 MHz)", 917.375, 250.0, 11, 5),
        RadioPreset("nz_868", "Australia / NZ", "New Zealand (868 MHz)", 869.525, 250.0, 11, 5),

        // Asia-Pacific & South America
        RadioPreset("jp_920", "Asia-Pacific", "Japan (920 MHz)", 920.600, 125.0, 9, 5),
        RadioPreset("kr_920", "Asia-Pacific", "Korea (920 MHz)", 922.100, 125.0, 9, 5),
        RadioPreset("tw_920", "Asia-Pacific", "Taiwan (922 MHz)", 922.500, 125.0, 9, 5),
        RadioPreset("my_919", "Asia-Pacific", "Malaysia (919 MHz)", 919.500, 125.0, 9, 5),
        RadioPreset("in_865", "Asia-Pacific", "India (865 MHz)", 865.500, 125.0, 9, 5),
        RadioPreset("br_915", "South America", "Brazil (915 MHz)", 915.200, 250.0, 10, 5),
        RadioPreset("ism_24", "Global 2.4 GHz", "2.4 GHz LoRa", 2400.000, 812.5, 9, 5)
    )

    fun findMatching(freqMhz: Double, bwKhz: Double, sf: Int, cr: Int): RadioPreset? {
        return all.firstOrNull {
            kotlin.math.abs(it.freqMhz - freqMhz) < 0.01 &&
                kotlin.math.abs(it.bwKhz - bwKhz) < 0.5 &&
                it.sf == sf &&
                it.cr == cr
        }
    }
}
