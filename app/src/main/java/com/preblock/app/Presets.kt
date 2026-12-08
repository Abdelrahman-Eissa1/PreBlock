package com.preblock.app

data class Preset(val name: String, val packages: Set<String>, val domains: Set<String>)

/** Popular apps people want to block, with their package names and websites. */
object Presets {
    val all = listOf(
        Preset(
            "TikTok",
            setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go"),
            setOf("tiktok.com")
        ),
        Preset("Instagram", setOf("com.instagram.android", "com.instagram.lite"), setOf("instagram.com")),
        Preset("Facebook", setOf("com.facebook.katana", "com.facebook.lite"), setOf("facebook.com")),
        Preset("Snapchat", setOf("com.snapchat.android"), setOf("snapchat.com")),
        Preset("Reddit", setOf("com.reddit.frontpage"), setOf("reddit.com")),
        Preset("Likee", setOf("video.like"), setOf("likee.video")),
        Preset("Bigo Live", setOf("sg.bigo.live"), setOf("bigo.tv")),
    )
}
