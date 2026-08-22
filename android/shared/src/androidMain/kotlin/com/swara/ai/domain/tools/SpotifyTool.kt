package com.swara.ai.domain.tools

import com.swara.ai.domain.integration.SpotifyIntegration

class SpotifyTool (
    private val spotifyIntegration: SpotifyIntegration
) : SwaraTool {
    override val name = "spotify_control"
    override val description = """
        Use this SwaraTool to control music playback on Spotify.
        Requires Spotify to be connected.
        Actions:
        - "play": Starts or resumes playback.
        - "pause": Pauses playback.
        - "next": Skips to the next track.
        - "search": Searches for a track or playlist.
    """.trimIndent()
    private val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "action" to mapOf(
                "type" to "string",
                "enum" to listOf("play", "pause", "next", "search"),
                "description" to "The playback action."
            ),
            "query" to mapOf(
                "type" to "string",
                "description" to "The search query (required if action is 'search')"
            )
        ),
        "required" to listOf("action")
    )
    
    override fun schema() = mapOf(
        "name" to name,
        "description" to description,
        "parameters" to parameters
    )

    // Low risk, Swara can play music without asking.
    override val riskLevel = ToolRiskLevel.LOW

    override suspend fun execute(args: Map<String, String>): String {
        if (!spotifyIntegration.isAuthenticated()) {
            return "Error: User is not authenticated with Spotify. Ask them to connect their account."
        }

        val token = spotifyIntegration.getValidAccessToken()
            ?: return "Error: Failed to retrieve valid access token."

        val action = args["action"] ?: return "Error: Missing 'action' parameter."

        return when (action) {
            "play" -> {
                // TODO: HTTP PUT https://api.spotify.com/v1/me/player/play
                "(MOCK) Started playing music on Spotify."
            }
            "pause" -> {
                // TODO: HTTP PUT https://api.spotify.com/v1/me/player/pause
                "(MOCK) Paused music on Spotify."
            }
            "next" -> {
                // TODO: HTTP POST https://api.spotify.com/v1/me/player/next
                "(MOCK) Skipped to next track."
            }
            "search" -> {
                val query = args["query"] ?: return "Error: Missing 'query'."
                // TODO: HTTP GET https://api.spotify.com/v1/search?q=$query&type=track
                "(MOCK) Searched for '$query' and started playback."
            }
            else -> "Error: Unknown action '$action'."
        }
    }
}
