package br.com.jarvis

import java.text.Normalizer
import java.util.Locale

internal const val YOUTUBE_PACKAGE = "com.google.android.youtube"

internal enum class YouTubeCommand {
    Next, Previous, Play, Exit, Stop;

    companion object {
        fun fromSpeech(text: String): YouTubeCommand? {
            val normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9 ]"), " ").trim().replace(Regex("\\s+"), " ")
                .removePrefix("jarvis ").removePrefix("sim ").removeSuffix(" por favor")
            return when (normalized) {
                "proximo video", "mostre o proximo video", "desca a tela" -> Next
                "video anterior", "mostre o video anterior", "suba a tela" -> Previous
                "iniciar esse video", "iniciar este video", "inicie esse video", "reproduza esse video", "reproduzir esse video",
                "tocar esse video", "toque esse video", "dar play", "play" -> Play
                "sair do video", "sair desse video", "saia do video", "feche o video", "fechar o video",
                "volte para os videos", "voltar para os videos" -> Exit
                "parar controle do youtube", "pare de ouvir" -> Stop
                else -> null
            }
        }
    }
}
