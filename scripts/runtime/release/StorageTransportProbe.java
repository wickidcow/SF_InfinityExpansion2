package networksprobe;

import com.xzavier0722.mc.plugin.slimefun4.storage.util.StorageCacheUtils;
import io.github.sefiraat.networks.network.NetworkRoot;
import io.github.sefiraat.networks.utils.NetworkTransferUtils;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.networks.cargo.CargoNet;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.utils.itemstack.ItemStackWrapper;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;
import net.guizhanss.infinityexpansion2.implementation.items.storage.StorageCache;
import net.guizhanss.infinityexpansion2.implementation.items.storage.StorageUnit;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Sign;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.block.sign.Side;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

/** Disposable Paper only. Real CargoUtils, registered Cargo node, two monitors and controller. */
public final class StorageTransportProbe extends JavaPlugin {
    private final String phase = System.getProperty("ie2.transport.phase", "");
    private Location where, node;
    private StorageUnit unit;
    private StorageCache cache;
    private BlockMenu menu, staging;
    private PairedIE2Topology topology;
    private CargoNet cargo;
    private Method insert, withdraw;

    @Override public void onEnable() {
        if (!"disposable".equals(System.getProperty("networks.paired.probe"))) {
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                where = new Location(Bukkit.getWorlds().getFirst(), 160, 100, 160);
                node = where.clone().add(0, 1, 0);
                where.getChunk().load();
                unit = (StorageUnit) SlimefunItem.getById("IE_STORAGE_UNIT_1");
                topology = new PairedIE2Topology(where);
                var controller = Slimefun.getDatabaseManager().getBlockDataController();
                if ("seed".equals(phase)) {
                    topology.create();
                    create(where, unit);
                    create(node, SlimefunItem.getById("CARGO_NODE_OUTPUT"));
                    awaitReady();
                } else {
                    controller.getChunkDataAsync(where.getChunk()).whenComplete((chunk, error) ->
                        Bukkit.getScheduler().runTask(this, () -> {
                            if (error != null) finish(error);
                            else awaitReady();
                        }));
                }
            } catch (Throwable t) { finish(t); }
        }, 40L);
    }

    private void create(Location location, SlimefunItem item) {
        var db = Slimefun.getDatabaseManager().getBlockDataController();
        require(StorageCacheUtils.getBlock(location) == null, "fresh fixture required");
        location.getBlock().setType(item.getItem().getType());
        var data = db.createBlock(location, item.getId());
        if (!data.isDataLoaded()) db.loadBlockData(data);
    }

    private void awaitReady() {
        new BukkitRunnable() {
            int attempts;
            @Override public void run() {
                try {
                    menu = StorageCacheUtils.getMenu(where);
                    if (menu == null || unit.getCaches().isEmpty() || StorageCacheUtils.getMenu(node) == null
                            || !topology.ready()) {
                        require(++attempts < 180, "storage, Cargo or Networks failed to initialize");
                        return;
                    }
                    cancel();
                    exercise();
                    menu.markDirty();
                    Slimefun.getDatabaseManager().getBlockDataController()
                        .saveBlockInventoryAsync(StorageCacheUtils.getBlock(where)).whenComplete((ignored, error) ->
                            Bukkit.getScheduler().runTask(StorageTransportProbe.this, () -> finish(error)));
                } catch (Throwable t) { cancel(); finish(t); }
            }
        }.runTaskTimer(this, 1L, 5L);
    }

    private void exercise() throws Throwable {
        require(Bukkit.isPrimaryThread() && !menu.hasViewer() && unit.getCaches().size() == 1,
            "one unloaded-GUI unit on server thread");
        cache = unit.getCaches().values().iterator().next();
        require(cache.getLimit() == 1024 && !cache.hasBlockedTransfer(), "verified reserve");
        var ctor = CargoNet.class.getDeclaredConstructor(Location.class);
        ctor.setAccessible(true);
        cargo = ctor.newInstance(node.clone().add(0, 2, 0));
        var utils = Class.forName(CargoNet.class.getPackageName() + ".CargoUtils");
        var network = CargoNet.class.getSuperclass();
        insert = utils.getDeclaredMethod("insert", network, Map.class, Block.class, Block.class,
            boolean.class, ItemStack.class, ItemStackWrapper.class);
        withdraw = utils.getDeclaredMethod("withdraw", network, Map.class, Block.class, Block.class, ItemStack.class);
        insert.setAccessible(true);
        withdraw.setAccessible(true);
        staging = buffer();
        var root = topology.resolve();
        switch (phase) {
            case "seed" -> {
                assertCount(0);
                deposit(1);
                assertCount(1);
                networkDeposit(root, 64);
                assertCount(65);
                topology.verifyView(topology.rebuild(root), sample(1), 65);
            }
            case "previous" -> {
                assertCount(65);
                topology.verifyView(root, sample(1), 65);
                // The north face crosses the chunk boundary. Only the fixture loads it.
                var sign = signBlock();
                var data = (WallSign) Material.OAK_WALL_SIGN.createBlockData();
                data.setFacing(BlockFace.NORTH);
                sign.setBlockData(data, false);
                var state = (Sign) sign.getState();
                state.getSide(Side.BACK).line(0, Component.text("Keep this"));
                require(state.update(false, false), "seed a blank-front sign on 2.0.27");
            }
            case "upgrade" -> {
                signBlock();
                tick();
                checkCapacityLore();
                assertCount(65);
                topology.verifyView(root, sample(1), 65);
                checkDisplay(65, false);
                take(64);
                checkDisplay(1, false);
                networkTake(root, 1);
                checkDisplay(0, false);
                deposit(1);
                checkDisplay(1, false);
                rejectForeignOwner(1);
                deposit(63);
                checkDisplay(64, false);
                deposit(1);
                checkDisplay(65, false);
                // A display refresh and toggle must never credit the ready stack again.
                toggleVoid();
                checkDisplay(65, true);
                toggleVoid();
                checkDisplay(65, false);
                rejectForeignOwner(65);
                for (int i = 0; i < 15; i++) deposit(64);
                deposit(63);
                checkDisplay(1088, false);
                deposit(1);
                require(checked(menu.getItemInSlot(10)) == 1, "overflow retained in physical input");
                checkDisplay(1088, false);
                take(1);
                tick();
                checkDisplay(1088, false);
                require(checked(menu.getItemInSlot(10)) == 0, "queued item entered exactly once");
                toggleVoid();
                deposit(1);
                checkDisplay(1088, true);
                require(checked(menu.getItemInSlot(10)) == 0, "only new overflow voided");
                topology.verifyView(topology.rebuild(root), sample(1), 1088);
            }
            case "verify" -> {
                signBlock();
                checkSign(1088);
                checkDisplay(1088, true);
                topology.verifyView(root, sample(1), 1088);
                toggleVoid();
                int delivered = 0;
                for (int i = 0; i < 17; i++) {
                    if (i % 2 == 0) networkTake(root, 64);
                    else take(64);
                    delivered += 64;
                    assertCount(1088 - delivered);
                }
                checkDisplay(0, false);
                require(checked(menu.getItemInSlot(10)) == 0 && delivered == 1088, "complete drain");
                var label = (Sign) signBlock().getState();
                label.getSide(Side.FRONT).line(0, Component.text("Player label"));
                require(label.update(false, false), "write custom label");
                tick();
                require(signLine(0).equals("Player label"), "manual label survives automatic refresh");
                require(cargoTake(1) == null, "no phantom item after restart and drain");
                require(NetworkTransferUtils.getHeldWithdrawalSourceCount() == 0, "unexpected quarantine");
            }
            default -> throw new AssertionError("unknown phase");
        }
    }

    private static final NamespacedKey OWNER = new NamespacedKey("transport", "owner");
    private ItemStack sample(int n) {
        var item = new ItemStack(Material.DIAMOND, n);
        item.editMeta(m -> m.getPersistentDataContainer().set(OWNER, PersistentDataType.STRING, "original"));
        return item;
    }

    private int checked(ItemStack item) {
        if (item == null || item.getType().isAir()) return 0;
        require(sample(1).isSimilar(item), "physical metadata changed");
        return item.getAmount();
    }

    private void assertCount(int expected) {
        require(!cache.hasBlockedTransfer() && !cache.hasUnassignedItems(), "held or unassigned storage");
        if (cache.getAmount() > 0) require(checked(cache.getItemStack()) == 1, "template identity");
        int total = cache.getAmount() + checked(menu.getItemInSlot(16));
        require(total == expected, "expected " + expected + " items, found " + total);
    }

    private void checkCapacityLore() {
        long[] limits = {1024, 6400, 25600, 102400, 409600, 1_600_000_000L,
            2_147_483_648L, 4_294_967_296L, 8_589_934_592L, 137_438_953_472L};
        for (int i = 0; i < limits.length; i++) {
            var tier = (StorageUnit) SlimefunItem.getById("IE_STORAGE_UNIT_" + (i + 1));
            require(tier.getCapacityLong() == limits[i] && lore(tier.getItem()).contains(
                "Reserve capacity " + format(limits[i]) + " items"), "registered capacity on tier " + (i + 1));
        }
    }

    private static String format(long n) { return String.format(java.util.Locale.US, "%,d", n); }
    private static String lore(ItemStack item) {
        return item.getItemMeta().lore().stream()
            .map(c -> PlainTextComponentSerializer.plainText().serialize(c))
            .collect(java.util.stream.Collectors.joining("|"));
    }

    private void checkDisplay(int expected, boolean voiding) throws Throwable {
        assertCount(expected);
        checkSign(expected);
        var access = MethodHandles.privateLookupIn(StorageUnit.Companion.getClass(), MethodHandles.lookup());
        var update = access.findVirtual(StorageUnit.Companion.getClass(), "updateDisplay",
            MethodType.methodType(void.class, BlockMenu.class, StorageCache.class, boolean.class));
        var data = StorageCacheUtils.getBlock(where);
        String saved = data.getData("stored_amount");
        var remaining = cache.getAmount();
        update.invoke(StorageUnit.Companion, menu, cache, true);
        var actual = lore(menu.getItemInSlot(4));
        require(actual.contains("Total " + format(expected) + "|")
            && actual.contains("Reserve " + format(remaining) + " / 1,024|")
            && actual.contains("Ready in output " + checked(menu.getItemInSlot(16)) + "|")
            && actual.endsWith("Void Excess " + (voiding ? "ON" : "OFF")), "rendered amount: " + actual);
        require(cache.getVoidExcess() == voiding && remaining == cache.getAmount()
            && Integer.toString(remaining).equals(saved) && saved.equals(data.getData("stored_amount")),
            "view must never change saved stock or overflow policy");
        assertCount(expected);
    }

    private Block signBlock() {
        var block = where.getBlock().getRelative(BlockFace.NORTH);
        block.getChunk().load();
        return block;
    }
    private String signLine(int index) {
        var state = (Sign) signBlock().getState();
        return PlainTextComponentSerializer.plainText().serialize(state.getSide(Side.FRONT).line(index));
    }
    private void checkSign(int total) {
        var state = (Sign) signBlock().getState();
        require(PlainTextComponentSerializer.plainText().serialize(state.getSide(Side.BACK).line(0)).equals("Keep this"),
            "back text survived");
        require(signLine(0).equals(total == 0 ? "Empty" : "Diamond") && signLine(3).equals(format(total)),
            "sign expected " + total + " got " + signLine(0) + "/" + signLine(3));
        getLogger().info("PASS no-viewer sign " + signLine(0) + " x " + signLine(3));
    }

    private void tick() {
        unit.getBlockTicker().tick(where.getBlock(), unit, StorageCacheUtils.getBlock(where));
    }
    private void toggleVoid() throws Exception {
        var toggle = StorageUnit.class.getDeclaredMethod("toggleVoid", BlockMenu.class);
        toggle.setAccessible(true);
        toggle.invoke(unit, menu);
    }
    private ItemStack cargoInsert(ItemStack item) throws Exception {
        return (ItemStack) insert.invoke(null, cargo, new HashMap<>(), node.getBlock(), where.getBlock(),
            false, item, ItemStackWrapper.wrap(item));
    }
    private void rejectForeignOwner(int expected) throws Exception {
        var other = sample(3);
        other.editMeta(m -> m.getPersistentDataContainer().set(OWNER, PersistentDataType.STRING, "other"));
        require(other.equals(cargoInsert(other.clone())), "reject a different PDC owner");
        require(checked(menu.getItemInSlot(10)) == 0, "no debit or queued replacement for other owner");
        assertCount(expected);
    }
    private void deposit(int n) throws Exception {
        var offered = sample(n);
        var rejected = cargoInsert(offered);
        if (rejected != null) {
            var wrapped = ItemStackWrapper.wrap(offered);
            throw new AssertionError("Cargo refused " + n + " at reserve " + cache.getAmount()
                + ", raw match=" + cache.matches(offered) + ", wrapped match=" + cache.matches(wrapped)
                + ", input=" + checked(menu.getItemInSlot(10)) + ", output=" + checked(menu.getItemInSlot(16))
                + ", routed slots=" + menu.getPreset()
                    .getSlotsAccessedByItemTransport(menu, ItemTransportFlow.INSERT, wrapped).length);
        }
        tick();
    }
    private ItemStack cargoTake(int n) throws Exception {
        return (ItemStack) withdraw.invoke(null, cargo, new HashMap<>(), node.getBlock(), where.getBlock(), sample(n));
    }
    private void take(int n) throws Exception {
        require(checked(cargoTake(n)) == n, "Cargo withdrawal " + n);
        tick();
    }
    private void networkDeposit(NetworkRoot root, int n) {
        staging.replaceExistingItem(0, sample(n));
        root.uncontrolAccessInput(staging.getLocation());
        require(NetworkTransferUtils.moveMenuSlotIntoNetwork(root, staging.getLocation(), staging, 0, n) == n
            && checked(staging.getItemInSlot(0)) == 0, "Networks deposit " + n);
        tick();
    }
    private void networkTake(NetworkRoot root, int n) {
        root.uncontrolAccessOutput(staging.getLocation());
        require(NetworkTransferUtils.moveNetworkItemIntoMenu(root, staging.getLocation(), staging, sample(1), n, 0) == n
            && checked(staging.getItemInSlot(0)) == n, "Networks withdrawal " + n);
        staging.replaceExistingItem(0, null);
        tick();
    }
    private BlockMenu buffer() {
        var preset = new BlockMenuPreset("IE2_TEST_BUFFER", "Disposable buffer") {
            @Override public void init() { setSize(9); }
            @Override public boolean canOpen(Block block, Player player) { return false; }
            @Override public int[] getSlotsAccessedByItemTransport(ItemTransportFlow flow) { return new int[]{0}; }
        };
        return new BlockMenu(preset, where.clone().add(3, 0, 3));
    }

    private static void require(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
    }
    private void finish(Throwable failure) {
        if (failure != null) failure.printStackTrace();
        try {
            where.getWorld().save();
            Files.writeString(getDataFolder().toPath().getParent().resolve("transport-" + phase + ".txt"),
                failure == null ? "PASS " + phase : "FAIL " + failure);
        } catch (Exception e) { e.printStackTrace(); }
        finally { Bukkit.shutdown(); }
    }
}
