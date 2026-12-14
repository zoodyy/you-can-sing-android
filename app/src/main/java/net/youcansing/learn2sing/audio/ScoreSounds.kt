package net.youcansing.learn2sing.audio

import net.youcansing.learn2sing.core.Defaults

/** Whether the score screen plays its ticks, landing and fanfare: Settings ▸ Audio. */
object ScoreSounds {
    const val enabledKey = "scoreSounds"
    const val defaultEnabled = true

    val isEnabled: Boolean get() = Defaults.bool(enabledKey) ?: defaultEnabled
}
