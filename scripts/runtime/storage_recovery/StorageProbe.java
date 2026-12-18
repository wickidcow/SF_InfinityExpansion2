package checks;

import io.github.sefiraat.networks.integrations.infinityexpansion2.IE2CacheTransferHold;
import io.github.thebusybiscuit.slimefun4.api.events.SlimefunBlockPlaceEvent;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockPlaceHandler;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.libraries.dough.blocks.BlockPosition;
import io.github.thebusybiscuit.slimefun4.libraries.dough.data.persistent.PersistentDataAPI;

import net.guizhanss.infinityexpansion2.core.persistent.PersistentStorageCacheType;
import net.guizhanss.infinityexpansion2.implementation.items.storage.StorageCache;
import net.guizhanss.infinityexpansion2.implementation.items.storage.StorageUnit;
import net.guizhanss.infinityexpansion2.utils.items.GuiItemsKt;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class StorageProbe extends JavaPlugin {
    private final String phase = System.getProperty("probe.phase", "");

    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    @Override
    public void onEnable() {
        require(
                "ie-test".equals(Bukkit.getWorlds().getFirst().getName())
                        && "127.0.0.1".equals(Bukkit.getIp())
                        && Bukkit.getOnlinePlayers().isEmpty()
                        && java.util.Set.of(
                                        "seed", "verify", "observe", "repeat", "init", "move",
                                        "after")
                                .contains(phase),
                "disposable server only");
        Bukkit.getScheduler()
                .runTaskLater(
                        this,
                        () -> {
                            for (int i = 1; i <= 6; i++)
                                Slimefun.getTickerTask().pauseItemTicker("IE_STORAGE_UNIT_" + i);
                            var chunk = Bukkit.getWorlds().getFirst().getChunkAt(256, 256);
                            chunk.addPluginChunkTicket(this);
                            Slimefun.getDatabaseManager()
                                    .getBlockDataController()
                                    .getChunkData(chunk);
                            Bukkit.getScheduler()
                                    .runTaskLater(
                                            this,
                                            () -> {
                                                try {
                                                    runChecks();
                                                    getLogger().info("IE PASS " + phase);
                                                } catch (Throwable t) {
                                                    t.printStackTrace();
                                                }
                                                Bukkit.shutdown();
                                            },
                                            60);
                        },
                        60);
    }

    private void runChecks() throws Exception {
        var blocks = Slimefun.getDatabaseManager().getBlockDataController();
        if (phase.equals("move") || phase.equals("after")) {
            for (int tier = 1; tier <= 6; tier++) {
                var loc = new Location(Bukkit.getWorlds().getFirst(), 4096 + tier, 112, 4099);
                var unit = (StorageUnit) SlimefunItem.getById("IE_STORAGE_UNIT_" + tier);
                var block = loc.getBlock();
                if (phase.equals("move")) {
                    require(
                            blocks.getBlockDataFromCache(loc) == null,
                            "placement needs fresh unit");
                    var original = block.getState();
                    block.setType(unit.getItem().getType(), false);
                    var data = blocks.createBlock(loc, unit.getId());
                    var held =
                            ItemStack.deserializeBytes(unit.getItem().serializeAsBytes())
                                    .asQuantity(1);
                    var meta = held.getItemMeta();
                    PersistentDataAPI.set(
                            meta,
                            StorageUnit.Companion.getSTORAGE_KEY(),
                            PersistentStorageCacheType.getTYPE(),
                            new StorageCache(
                                    new ItemStack(Material.EMERALD),
                                    731,
                                    unit.getCapacity(),
                                    true));
                    held.setItemMeta(meta);
                    var player =
                            (Player)
                                    java.lang.reflect.Proxy.newProxyInstance(
                                            Player.class.getClassLoader(),
                                            new Class<?>[] {Player.class},
                                            (proxy, method, args) -> {
                                                if (method.getName().equals("sendMessage"))
                                                    return null;
                                                throw new UnsupportedOperationException(
                                                        method.getName());
                                            });
                    for (int type = 0; type < 4; type++) {
                        var shell = held.clone();
                        if (type == 1) shell.setAmount(2);
                        if (type >= 2) {
                            final int test = type;
                            shell.editMeta(
                                    m -> {
                                        var pdc = m.getPersistentDataContainer();
                                        var key = StorageUnit.Companion.getSTORAGE_KEY();
                                        var tag =
                                                org.bukkit.persistence.PersistentDataType
                                                        .TAG_CONTAINER;
                                        var raw = pdc.get(key, tag);
                                        if (test == 2)
                                            raw.remove(
                                                    new NamespacedKey(
                                                            "infinityexpansion2", "amount"));
                                        else
                                            raw.set(
                                                    new NamespacedKey(
                                                            "infinityexpansion2", "future"),
                                                    org.bukkit.persistence.PersistentDataType
                                                            .INTEGER,
                                                    9);
                                        pdc.set(key, tag, raw);
                                    });
                        }
                        var before = shell.clone();
                        var pre = new SlimefunBlockPlaceEvent(player, shell, block, unit);
                        Bukkit.getPluginManager().callEvent(pre);
                        require(
                                pre.isCancelled() == (type != 0) && before.equals(shell),
                                "preflight type " + type);
                    }
                    var event =
                            new BlockPlaceEvent(
                                    block, original, block, held, player, true, EquipmentSlot.HAND);
                    unit.callItemHandler(
                            BlockPlaceHandler.class, handler -> handler.onPlayerPlace(event));
                    require(!event.isCancelled(), "placement cancelled");
                    data.getBlockMenu().getPreset().newInstance(data.getBlockMenu(), block);
                }
                var d = blocks.getBlockDataFromCache(loc);
                var placed = unit.getCaches().get(new BlockPosition(loc));
                require(
                        placed != null
                                && !placed.hasBlockedTransfer()
                                && placed.getAmount() == 731
                                && placed.getVoidExcess()
                                && placed.getItemStack().equals(new ItemStack(Material.EMERALD)),
                        "placed tier " + tier);
                require(
                        GuiItemsKt.removeDisplayItem(d.getBlockMenu().getItemInSlot(13))
                                        .equals(placed.getItemStack())
                                && d.getData("stored_amount").equals("731")
                                && d.getData("void_excess").equals("true"),
                        "placed data " + tier);
            }
            getLogger().info("IE filled placement passed all tiers");
        }
        String[] counts = {
            "731",
            "0",
            "76",
            "115",
            "73",
            "99",
            "oops",
            "2147483648",
            "-1",
            "81",
            null,
            "123",
            "12",
            "783",
            "5",
            "112"
        };
        for (int i = 0; i < counts.length; i++) {
            String id = "IE_STORAGE_UNIT_" + (1 + i % 6);
            var loc = new Location(Bukkit.getWorlds().getFirst(), 4096 + i, 112, 4096);
            var unit = (StorageUnit) SlimefunItem.getById(id);
            require(unit != null, id);
            String v = i == 9 ? "1" : i == 11 ? null : String.valueOf(i % 2 == 0);
            var input = new ItemStack(Material.DIAMOND, 11);
            var output = new ItemStack(Material.DIAMOND, 37);
            var data = blocks.getBlockDataFromCache(loc);
            if (phase.equals("init")) {
                require(data == null, "already seeded");
                loc.getBlock().setType(unit.getItem().getType(), false);
                data = blocks.createBlock(loc, id);
                continue;
            }
            if (phase.equals("seed")) {
                var menu = data.getBlockMenu();
                if (counts[i] != null) data.setData("stored_amount", counts[i]);
                if (v != null) data.setData("void_excess", v);
                var display = GuiItemsKt.toDisplayItem(new ItemStack(Material.DIAMOND));
                if (i == 12) display.setAmount(3);
                if (i == 13) display = new ItemStack(Material.EMERALD);
                menu.replaceExistingItem(13, i == 14 ? new ItemStack(Material.AIR) : display);
                menu.replaceExistingItem(10, input);
                menu.replaceExistingItem(16, output);
                menu.markDirty();
                continue;
            }
            require(data != null, "missing block " + i);
            var menu = data.getBlockMenu();
            var cache = unit.getCaches().get(new BlockPosition(loc));
            var item = menu.getItemInSlot(13);
            getLogger()
                    .info(
                            "IE CASE "
                                    + i
                                    + " saved="
                                    + data.getData("stored_amount")
                                    + "/"
                                    + data.getData("void_excess")
                                    + " slot="
                                    + (item == null
                                            ? "null"
                                            : item.getType() + "x" + item.getAmount())
                                    + " cache="
                                    + (cache == null
                                            ? "missing"
                                            : cache.getAmount()
                                                    + "/"
                                                    + cache.getVoidExcess()
                                                    + " held="
                                                    + cache.hasBlockedTransfer()));
            if (phase.equals("observe")) continue;
            require(cache != null, "no cache " + i);
            boolean good = i < 6 || i == 15;
            require(
                    cache.hasBlockedTransfer() != good
                            && IE2CacheTransferHold.isBlocked(cache) != good,
                    "guard mismatch " + i);
            if (i == 12) require(item.getAmount() == 3, "rewrote malformed stack");
            if (i == 13)
                require(item.equals(new ItemStack(Material.EMERALD)), "changed unmarked template");
            if (i == 14)
                require(item == null || item.getType().isAir(), "inferred missing identity");
            if (!good || !phase.equals("after")) {
                require(
                        input.equals(menu.getItemInSlot(10))
                                && output.equals(menu.getItemInSlot(16)),
                        "buffers " + i);
                require(
                        java.util.Objects.equals(counts[i], data.getData("stored_amount"))
                                && java.util.Objects.equals(v, data.getData("void_excess")),
                        "ledger " + i);
                if (good)
                    require(
                            cache.getAmount() == Integer.parseInt(counts[i])
                                    && cache.getVoidExcess() == Boolean.parseBoolean(v),
                            "good cache " + i);
            }
            if (!good) {
                require(
                        !cache.beginInputReceipt() && cache.increaseAmount(8) == 8,
                        "held input " + i);
                var ticker = unit.getBlockTicker();
                var block = loc.getBlock();
                for (int n = 0; n < 100; n++) ticker.tick(block, unit, data);
                require(
                        input.equals(menu.getItemInSlot(10))
                                && output.equals(menu.getItemInSlot(16)),
                        "held tick " + i);
                continue;
            }
            if (phase.equals("move")) unit.getBlockTicker().tick(loc.getBlock(), unit, data);
            if (phase.equals("move") || phase.equals("after")) {
                int total = Integer.parseInt(counts[i]) + 48;
                var actual = menu.getItemInSlot(16);
                var remaining = menu.getItemInSlot(10);
                require(remaining == null || remaining.getType().isAir(), "input not debited " + i);
                require(
                        actual.equals(new ItemStack(Material.DIAMOND, Math.min(total, 64))),
                        "output " + i);
                require(
                        cache.getAmount() + actual.getAmount() == total
                                && !cache.hasBlockedTransfer(),
                        "conservation " + i);
                require(
                        data.getData("stored_amount").equals(Integer.toString(cache.getAmount()))
                                && v.equals(data.getData("void_excess")),
                        "persisted debit " + i);
            }
            if (phase.equals("repeat") && i == 15) {
                var before = item.clone();
                cache.setAmount(999);
                menu.getPreset().newInstance(menu, loc.getBlock());
                require(
                        cache.hasBlockedTransfer() && IE2CacheTransferHold.isBlocked(cache),
                        "stale cache not held");
                require(
                        menu.getItemInSlot(13).equals(before)
                                && data.getData("stored_amount").equals("112"),
                        "stale write");
            }
        }
    }
}
