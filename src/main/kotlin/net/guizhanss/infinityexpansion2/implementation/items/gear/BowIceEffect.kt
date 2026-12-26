package net.guizhanss.infinityexpansion2.implementation.items.gear

import org.bukkit.Effect
import org.bukkit.Material
import org.bukkit.entity.LivingEntity

/** Keep the original block break sound and particles (level event 2001) across Paper API renames. */
internal object BowIceEffect {
    // Resolve once against the running server. In 26.3 DESTROY_BLOCK became the silent event 2014.
    val effect = enumValues<Effect>().let { effects ->
        effects.firstOrNull { it.name == "DESTROY_BLOCK_WITH_SOUND" }
            ?: effects.firstOrNull { it.name == "DESTROY_BLOCK" } // 26.2
            ?: Effect.valueOf("STEP_SOUND") // 1.21.11 and 26.1
    }

    fun play(target: LivingEntity) {
        val world = target.world
        val ice = Material.ICE.createBlockData()
        world.playEffect(target.location, effect, ice)
        world.playEffect(target.eyeLocation, effect, ice)
    }
}
