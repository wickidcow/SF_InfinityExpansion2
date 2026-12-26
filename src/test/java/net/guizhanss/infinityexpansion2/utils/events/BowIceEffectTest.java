package net.guizhanss.infinityexpansion2.utils.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import net.guizhanss.infinityexpansion2.implementation.items.gear.BowIceEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockito.ArgumentCaptor;

class BowIceEffectTest {
    @Test
    void baselinePlaysIceAtBothImpactPointsWithoutChangingBlocks() {
        MockBukkit.mock();
        try {
            var world = mock(World.class);
            var target = mock(LivingEntity.class);
            var feet = new Location(world, 1, 64, 2);
            var eyes = new Location(world, 1, 65.6, 2);
            when(target.getWorld()).thenReturn(world);
            when(target.getLocation()).thenReturn(feet);
            when(target.getEyeLocation()).thenReturn(eyes);

            var effect = BowIceEffect.INSTANCE.getEffect();
            assertEquals("STEP_SOUND", effect.name());
            BowIceEffect.INSTANCE.play(target);

            var data = ArgumentCaptor.forClass(BlockData.class);
            verify(world).playEffect(eq(feet), eq(effect), data.capture());
            verify(world).playEffect(eq(eyes), eq(effect), data.capture());
            for (var ice : data.getAllValues()) assertEquals(Material.ICE, ice.getMaterial());
            verifyNoMoreInteractions(world);
        } finally {
            MockBukkit.unmock();
        }
    }
}
