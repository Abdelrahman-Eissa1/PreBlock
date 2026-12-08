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

    /**
     * Extra names offered as suggestions when typing an app's name (text only, no logos).
     * Single letters or very generic words are left out so they don't match other apps by mistake.
     */
    val moreNames = listOf(
        "YouTube", "Threads", "Pinterest", "Tumblr", "Twitch", "Discord", "Telegram",
        "BeReal", "Kwai", "Snack Video", "Tinder", "Bumble", "Netflix",
        "Roblox", "Minecraft", "PUBG MOBILE", "Free Fire", "Candy Crush Saga",
        "Clash of Clans", "Clash Royale", "Subway Surfers", "Call of Duty",
        "Temu", "SHEIN", "AliExpress", "Amazon Shopping"
    )
}
