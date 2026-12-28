package com.music.sorae.data.intelligence

import java.text.Normalizer
import java.util.Locale

/** Local parser for a documented subset of music requests. No invented catalog data. */
object IntelligenceCommand {
    enum class Field { ANY, ARTIST, TITLE, ALBUM }
    data class Request(
        val mode: IntelligenceEngine.Mode = IntelligenceEngine.Mode.PERSONAL,
        val query: String = "",
        val field: Field = Field.ANY,
        val count: Int = 30,
        val favoritesOnly: Boolean = false,
        val hourOverride: Int? = null,
    )

    private val countPattern = Regex("""(?<!\d)(\d{1,3})\s*(?:曲|(?:songs?|tracks?)\b)|(?<!\d)(\d{1,3})\s+(?=(?:unplayed|recently added|favorite|favourite|liked)\b)""", RegexOption.IGNORE_CASE)
    private val jpAction = Regex("""(?:を)?\s*(?:選んで|流して|再生して|作って|お願い(?:します)?|ください)(?:ください)?$""")
    private val enAction = Regex("""^(?:please\s+)?(?:play|recommend|pick|choose|make|give me)(?:\s+me)?\b\s*""", RegexOption.IGNORE_CASE)

    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC).trim().lowercase(Locale.ROOT)

    fun parse(input: String): Request? {
        val source = Normalizer.normalize(input, Normalizer.Form.NFKC)
            .trim().trimEnd('。', '！', '？', '.', '!', '?').trim()
        if (source.isEmpty() || source.length > 180) return null
        val counts = countPattern.findAll(source).toList()
        if (counts.size > 1) return null
        val count = counts.singleOrNull()?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.toIntOrNull() ?: 30
        if (count !in 1..50) return null
        val body = countPattern.replace(source, " ").replace(Regex("""\s+"""), " ").trim()
        val jp = jpAction.replace(body, "").trim().removeSuffix("を").trim()
        val en = enAction.replace(body, "").trim()
            .replace(Regex("""^(?:songs?|tracks?)\s+""", RegexOption.IGNORE_CASE), "").trim()
        val lower = normalize(en)
        fun request(mode: IntelligenceEngine.Mode = IntelligenceEngine.Mode.PERSONAL,
                    query: String = "", field: Field = Field.ANY,
                    favorites: Boolean = false, hour: Int? = null) =
            Request(mode, query, field, count, favorites, hour)

        if (jp in setOf("おすすめ", "おすすめの曲", "おすすめ曲", "おまかせ", "好きな曲", "よく聴く曲", "曲") ||
            lower in setOf("recommendations", "recommended songs", "for me", "my mix", "songs", "tracks") ||
            (counts.isNotEmpty() && (jp.isEmpty() || lower.isEmpty()))) return request()
        if (jp in setOf("お気に入り", "お気に入りの曲", "いいねした曲") ||
            lower in setOf("favorites", "favourites", "favorite songs", "favourite songs", "liked songs", "my favorites"))
            return request(favorites = true)
        if (jp in setOf("未聴", "未聴曲", "未聴の曲", "まだ聴いていない曲", "聴いていない曲",
                "まだ聴いたことのない曲", "聴いたことのない曲", "再生履歴にない曲", "未再生の曲") ||
            lower in setOf("unplayed", "unplayed songs", "unheard songs", "i haven't played", "i have not played"))
            return request(IntelligenceEngine.Mode.UNPLAYED)
        if (jp in setOf("最近追加した曲", "最近追加した音楽", "最近取り込んだ曲", "最近追加") ||
            lower in setOf("recently added", "recently added songs", "recently imported"))
            return request(IntelligenceEngine.Mode.RECENTLY_ADDED)
        val hour = when (jp) {
            "朝", "朝に聴く曲", "朝の曲", "朝のミックス" -> 6
            "昼", "昼に聴く曲", "昼の曲", "昼のミックス" -> 12
            "夕方", "夕方に聴く曲", "夕方の曲", "夕方のミックス" -> 18
            "夜", "夜に聴く曲", "夜の曲", "夜のミックス" -> 21
            "深夜", "深夜に聴く曲", "深夜の曲", "深夜のミックス" -> 0
            else -> when (lower) {
                "morning mix", "morning songs" -> 6
                "afternoon mix", "afternoon songs" -> 12
                "evening mix", "evening songs", "night mix" -> 21
                "late night mix" -> 0
                else -> null
            }
        }
        if (hour != null) return request(IntelligenceEngine.Mode.TIME_MIX, hour = hour)
        if (jp in setOf("時間帯ミックス", "今の時間帯の曲", "今の時間帯") ||
            lower in setOf("time mix", "mix for now"))
            return request(IntelligenceEngine.Mode.TIME_MIX)
        fun term(value: String): String = value.trim().trim('"', '「', '」', '『', '』').trim()
        fun matched(pattern: Regex, text: String, field: Field): Request? =
            pattern.matchEntire(text)?.groupValues?.get(1)?.let(::term)
                ?.takeIf { it.isNotBlank() }?.let { request(query = it, field = field) }
        matched(Regex("""(?:アーティスト|歌手)\s*[「『"](.+?)[」』"](?:の曲)?"""), jp, Field.ARTIST)?.let { return it }
        matched(Regex("""(?:曲名|タイトル)\s*[「『"](.+?)[」』"]"""), jp, Field.TITLE)?.let { return it }
        matched(Regex("""アルバム\s*[「『"](.+?)[」』"](?:の曲|から)?"""), jp, Field.ALBUM)?.let { return it }
        val unsupported = setOf("元気", "悲しい", "切ない", "勉強", "集中", "睡眠", "リラックス", "運動", "新曲", "人気", "ロック", "ジャズ", "ポップ")
        if (unsupported.none { jp.contains(it) }) {
            matched(Regex("""(.+?)\s*の曲"""), jp, Field.ARTIST)?.let { return it }
        }
        matched(Regex("""by\s+(.+)""", RegexOption.IGNORE_CASE), en, Field.ARTIST)?.let { return it }
        matched(Regex("""(?:title|track named|song named)\s+(.+)""", RegexOption.IGNORE_CASE), en, Field.TITLE)?.let { return it }
        matched(Regex("""(?:album|from album)\s+(.+)""", RegexOption.IGNORE_CASE), en, Field.ALBUM)?.let { return it }
        return null
    }
}
