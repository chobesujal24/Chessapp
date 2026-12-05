package com.example.chess

import com.example.R

enum class StudioPlayMode(val id: String, val displayName: String) {
    ANALYZE("analyze", "Analyze"),
    PLAY_BOT("play_bot", "Play Bot"),
    PLAY_COACH("play_coach", "Coach");

    companion object {
        fun fromId(id: String): StudioPlayMode = entries.firstOrNull { it.id == id } ?: ANALYZE
    }
}

data class ChessBotProfile(
    val id: String,
    val name: String,
    val rating: Int,
    val badge: String,
    val tier: String,
    val description: String,
    val avatarRes: Int,
    val aggression: Float,
    val tacticalSharpness: Float,
    val riskAppetite: Float,
    val blunderRealism: Float,
    val searchDepth: Int,
    val greeting: String,
    val onCaptureLines: List<String>,
    val onCheckLines: List<String>,
    val onQuietLines: List<String>
) {
    fun toMaiaConfig(): MaiaPersonalityConfig = MaiaPersonalityConfig(
        targetElo = rating,
        aggression = aggression,
        tacticalSharpness = tacticalSharpness,
        riskAppetite = riskAppetite,
        blunderRealism = blunderRealism,
        openingStyle = tier
    )
}

object ChessBotRoster {
    val bots: List<ChessBotProfile> = listOf(
        ChessBotProfile(
            id = "bot_martin",
            name = "Martin",
            rating = 250,
            badge = "250",
            tier = "Beginner",
            description = "Friendly beginner bot who loves simple moves and leaves tactical gifts.",
            avatarRes = R.drawable.avatar_bot_martin,
            aggression = 0.25f,
            tacticalSharpness = 0.15f,
            riskAppetite = 0.65f,
            blunderRealism = 0.92f,
            searchDepth = 1,
            greeting = "Hey! I'm Martin (250). Let's play a relaxed game—don't go too hard on me!",
            onCaptureLines = listOf("Ooh, I saw a free piece!", "Hope that trade works out for me!"),
            onCheckLines = listOf("Check! Wait, is that good?", "Look out, check!"),
            onQuietLines = listOf("Hmm, I'll move this guy here.", "Your turn! You're playing well.", "I like how this square looks.")
        ),
        ChessBotProfile(
            id = "bot_emir",
            name = "Emir",
            rating = 800,
            badge = "800",
            tier = "Novice",
            description = "Developing club learner who fights for the center but misses deeper tactics.",
            avatarRes = R.drawable.avatar_bot_emir,
            aggression = 0.45f,
            tacticalSharpness = 0.38f,
            riskAppetite = 0.50f,
            blunderRealism = 0.65f,
            searchDepth = 1,
            greeting = "Hi, I'm Emir (800). I've been practicing my openings—let's see what you've got!",
            onCaptureLines = listOf("Nice trade, let's simplify.", "I'll take that material!"),
            onCheckLines = listOf("Check! Keeping the initiative.", "Let's test your king safety."),
            onQuietLines = listOf("Developing another piece.", "Solid move—let me think...", "Trying to hold the center.")
        ),
        ChessBotProfile(
            id = "bot_nelson",
            name = "Nelson",
            rating = 1300,
            badge = "1300",
            tier = "Aggressive",
            description = "Infamous early-Queen attacker who punishes passive play and loves wild attacks.",
            avatarRes = R.drawable.avatar_bot_nelson,
            aggression = 0.95f,
            tacticalSharpness = 0.72f,
            riskAppetite = 0.88f,
            blunderRealism = 0.42f,
            searchDepth = 2,
            greeting = "I'm Nelson (1300). Ready to defend against my Queen? Attack is the best defense!",
            onCaptureLines = listOf("Boom! Your defenses are cracking!", "My attack never slows down!"),
            onCheckLines = listOf("Check! Nowhere to hide your King!", "Feel the pressure—Check!"),
            onQuietLines = listOf("Setting up a nasty battery...", "Watch your f7/f2 square!", "Let's keep the board on fire!")
        ),
        ChessBotProfile(
            id = "bot_wendy",
            name = "Wendy",
            rating = 1500,
            badge = "1500",
            tier = "Club Tactician",
            description = "Balanced 1500 club fighter with clean development and sharp forks.",
            avatarRes = R.drawable.avatar_bot_wendy,
            aggression = 0.64f,
            tacticalSharpness = 0.74f,
            riskAppetite = 0.52f,
            blunderRealism = 0.28f,
            searchDepth = 2,
            greeting = "Wendy (1500) here! Play clean tactics and don't leave loose pieces undefended.",
            onCaptureLines = listOf("Clean tactical win!", "I calculated that capture two moves ago."),
            onCheckLines = listOf("Check! Precision tempo.", "Keeping your King off-balance."),
            onQuietLines = listOf("Improving my worst piece.", "Solid positional squeeze.", "Let's see how you respond to this.")
        ),
        ChessBotProfile(
            id = "bot_antonio",
            name = "Antonio",
            rating = 1900,
            badge = "1900",
            tier = "Expert",
            description = "Classical tournament expert who punishes structural weaknesses relentlessly.",
            avatarRes = R.drawable.avatar_bot_antonio,
            aggression = 0.56f,
            tacticalSharpness = 0.88f,
            riskAppetite = 0.35f,
            blunderRealism = 0.12f,
            searchDepth = 3,
            greeting = "Antonio (1900). Let's play a serious classical struggle—every square counts.",
            onCaptureLines = listOf("Exact calculation. Material secured.", "Structurally decisive trade."),
            onCheckLines = listOf("Check. Tightening the net.", "Forcing sequence initiated."),
            onQuietLines = listOf("Claiming the critical outpost.", "Quiet prophylaxis.", "Maintaining long-term pressure.")
        ),
        ChessBotProfile(
            id = "bot_komodo",
            name = "Komodo GM",
            rating = 2600,
            badge = "GM 2600",
            tier = "Grandmaster",
            description = "Maximum local search strength with near-zero tactical error rate.",
            avatarRes = R.drawable.avatar_bot_komodo,
            aggression = 0.72f,
            tacticalSharpness = 0.99f,
            riskAppetite = 0.25f,
            blunderRealism = 0.02f,
            searchDepth = 4,
            greeting = "Komodo GM (2600) initialized. Full alpha-beta tactical calculation engaged.",
            onCaptureLines = listOf("Forced material conversion.", "Tactical refutation executed."),
            onCheckLines = listOf("Check. King shelter compromised.", "Forcing line continues."),
            onQuietLines = listOf("Optimal positional pressure.", "Restricting all counterplay.", "Engine precision maintained.")
        )
    )

    fun byId(id: String): ChessBotProfile = bots.firstOrNull { it.id == id } ?: bots[2]

    fun banterForMove(bot: ChessBotProfile, san: String, isCapture: Boolean, isCheck: Boolean, ply: Int): String {
        val pool = when {
            isCheck -> bot.onCheckLines
            isCapture -> bot.onCaptureLines
            else -> bot.onQuietLines
        }
        val line = pool[ply % pool.size]
        return "${bot.name} played $san — \"$line\""
    }
}
