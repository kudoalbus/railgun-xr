package studio.kudo.arcrelay.data

import android.content.Context

internal interface ScoreRepository {
    val best: Int
    fun submit(score: Int)
}

internal class HighScores(context: Context) : ScoreRepository {
    private val values = context.getSharedPreferences("scores", Context.MODE_PRIVATE)
    override val best get() = values.getInt("best",0)
    override fun submit(score: Int) {
        if (score > best) values.edit().putInt("best",score).apply()
    }
}
