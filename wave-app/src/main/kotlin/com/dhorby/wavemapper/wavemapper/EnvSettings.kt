package com.dhorby.wavemapper.wavemapper

object EnvSettings {
    val MAPS_API_KEY: String = System.getenv("MAPS_API_KEY") ?: ""
    val GEOCODING_API_KEY: String = System.getenv("GEOCODING_API_KEY") ?: ""
    val RUN_WITH_LOCAL_KEYS: Boolean = System.getenv("RUN_WITH_LOCAL_KEYS").toBoolean()
    val ENABLE_NDBC: Boolean = System.getenv("ENABLE_NDBC")?.takeIf(String::isNotBlank)?.toBoolean() ?: true
    val ENABLE_IRISH_MARINE: Boolean = System.getenv("ENABLE_IRISH_MARINE")?.takeIf(String::isNotBlank)?.toBoolean() ?: true
}
