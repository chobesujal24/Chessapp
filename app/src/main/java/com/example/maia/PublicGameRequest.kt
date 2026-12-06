package com.example.maia

import android.net.Uri

/** Fixed public APIs only. No credentials, proxy URLs, or server-provided addresses. */
internal object PublicGameRequest {
    fun target(uri: Uri): String? {
        val user = uri.getQueryParameter("user") ?: return null
        if (!user.matches(Regex("[A-Za-z0-9_-]{1,64}"))) return null
        val site = uri.getQueryParameter("site")
        val path = uri.getQueryParameter("path")
        return when (site) {
            "chesscom" -> {
                val base = "https://api.chess.com/pub/player/${user.lowercase(java.util.Locale.ROOT)}/games"
                when (path) {
                    "archives" -> "$base/archives"
                    "month" -> {
                        val year = uri.getQueryParameter("year") ?: return null
                        val month = uri.getQueryParameter("month") ?: return null
                        if (!year.matches(Regex("20[0-9]{2}")) || !month.matches(Regex("0[1-9]|1[0-2]"))) return null
                        "$base/$year/$month"
                    }
                    else -> null
                }
            }
            "lichess" -> {
                if (path != "games") return null
                val max = uri.getQueryParameter("max")?.toIntOrNull() ?: return null
                val category = uri.getQueryParameter("category") ?: return null
                if (max !in 1..5000 || category !in setOf("all", "bullet", "blitz", "rapid", "classical")) return null
                val since = uri.getQueryParameter("since")
                val until = uri.getQueryParameter("until")
                if (listOfNotNull(since, until).any { it.toLongOrNull()?.let { n -> n in 0L..4_102_444_800_000L } != true }) return null
                if (since != null && until != null && since.toLong() > until.toLong()) return null
                val builder = Uri.parse("https://lichess.org/api/games/user/$user").buildUpon()
                    .appendQueryParameter("max", max.toString()).appendQueryParameter("pgnInJson", "true")
                    .appendQueryParameter("moves", "true").appendQueryParameter("tags", "true")
                    .appendQueryParameter("clocks", "false").appendQueryParameter("evals", "false")
                    .appendQueryParameter("opening", "false").appendQueryParameter("ongoing", "false")
                    .appendQueryParameter("finished", "true").appendQueryParameter("sort", "dateDesc")
                    .appendQueryParameter("perfType", if (category == "all") "ultraBullet,bullet,blitz,rapid,classical,correspondence" else category)
                if (since != null) builder.appendQueryParameter("since", since)
                if (until != null) builder.appendQueryParameter("until", until)
                builder.build().toString()
            }
            else -> null
        }
    }
}
