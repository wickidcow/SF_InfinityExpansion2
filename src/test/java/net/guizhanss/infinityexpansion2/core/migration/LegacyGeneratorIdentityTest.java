package net.guizhanss.infinityexpansion2.core.migration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import java.util.HashMap;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

class LegacyGeneratorIdentityTest {
    @Test
    void leaveSpaceForLateExtraToolsRegistrationWithoutLosingTheRealIE1Generator() {
        MockBukkit.mock();
        try (var core = mockStatic(Slimefun.class, RETURNS_DEEP_STUBS)) {
            var registry = Slimefun.getRegistry();
            var ids = new HashMap<String, SlimefunItem>();
            when(registry.getSlimefunItemIds()).thenReturn(ids);
            var generator = mock(SlimefunItem.class);
            when(generator.getId()).thenReturn("IE_COBBLESTONE_GENERATOR");
            ids.put(generator.getId(), generator);
            var solar = mock(SlimefunItem.class);
            when(solar.getId()).thenReturn("IE_SOLAR_PANEL");
            ids.put(solar.getId(), solar);
            var corePanel = mock(SlimefunItem.class);
            when(corePanel.getId()).thenReturn("SOLAR_PANEL");
            ids.put(corePanel.getId(), corePanel);
            var mapper = LegacyIdMapper.INSTANCE;
            var bridge = new SlimefunCompatibilityBridge();
            bridge.installStartupAliases();
            bridge.installLegacyAliases();

            assertSame(corePanel, ids.get("SOLAR_PANEL"));
            assertFalse(mapper.resolvedAliases().containsKey("SOLAR_PANEL"));
            assertNull(mapper.targetFor("SOLAR_PANEL"));
            assertSame(solar, ids.get("BASIC_PANEL"));
            assertEquals(solar.getId(), mapper.resolvedAliases().get("BASIC_PANEL"));
            ids.put("BASIC_PANEL", generator);
            assertFalse(mapper.resolvedStartupAliases().containsKey("BASIC_PANEL"));
            assertFalse(mapper.resolvedAliases().containsKey("BASIC_PANEL"));
            assertNull(mapper.targetFor("BASIC_PANEL"));

            assertSame(generator, ids.get("BASIC_COBBLE_GEN"));
            assertEquals(generator.getId(), mapper.targetFor("BASIC_COBBLE_GEN"));
            assertFalse(ids.containsKey("COBBLESTONE_GENERATOR"));
            assertFalse(mapper.resolvedAliases().containsKey("COBBLESTONE_GENERATOR"));
            assertNull(mapper.targetFor("COBBLESTONE_GENERATOR"));

            var extra = mock(SlimefunItem.class);
            when(extra.getId()).thenReturn("COBBLESTONE_GENERATOR");
            ids.put(extra.getId(), extra);
            bridge.installLegacyAliases();
            assertSame(extra, ids.get(extra.getId()));
            assertFalse(mapper.resolvedAliases().containsKey(extra.getId()));
            assertNull(mapper.targetFor(extra.getId()));
        } finally {
            MockBukkit.unmock();
        }
    }
}
