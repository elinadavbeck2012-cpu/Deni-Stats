plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Compiles only the Android-free template sources of the app, so they can be rendered with Java2D.
sourceSets {
    main {
        kotlin {
            srcDir("../app/src/main/java")
            include(
                "il/deni/tracker/gameday/gfx/Gfx.kt",
                "il/deni/tracker/gameday/GameDayStyle.kt",
                "il/deni/tracker/gameday/GameDayTemplates.kt",
                "il/deni/tracker/gameday/TradeTemplates.kt",
                "il/deni/tracker/gameday/Decor.kt",
                "il/deni/tracker/trade/Trade.kt",
                "il/deni/tracker/news/NewsGlossary.kt",
                "il/deni/tracker/news/NewsModels.kt",
                "il/deni/tracker/news/BannerGeometry.kt",
                "il/deni/tracker/domain/TeamNames.kt",
                "il/deni/tracker/domain/Models.kt",
            )
        }
        resources.srcDir("../app/src/main/resources")
    }
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    testImplementation("junit:junit:4.13.2")
}



tasks.test {
    // JDK 21 is installed here; the toolchain request above is only a hint, so fall back gracefully
    systemProperty("java.awt.headless", "true")
    environment("DENI_OUT_DIR", System.getenv("DENI_OUT_DIR") ?: "")
}
