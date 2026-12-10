package verification;

import com.xzavier0722.mc.plugin.slimefun4.storage.controller.SlimefunBlockData;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.services.stability.ResourcePackDoctorService;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.libraries.dough.blocks.BlockPosition;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import net.guizhanss.infinityexpansion2.implementation.items.storage.StorageCache;
import net.guizhanss.infinityexpansion2.implementation.items.storage.StorageUnit;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

/** Disposable, native Paper fixture; uses the registered StorageUnit ticker and actual saved menus. */
public final class NativeNumericStorageProbe extends JavaPlugin {
    private static final int INPUT = 10, TEMPLATE = 13, OUTPUT = 16;
    private static final NamespacedKey DISPLAY = new NamespacedKey("infinityexpansion2", "display_item");
    private static final NamespacedKey OWNER = new NamespacedKey("numericprobe", "owner");
    private static final int POSITIVE_COUNT = 3, ZERO_KNOWN = 3, ZERO_CUSTOM = 4;
    private static final String[] IDS = {"STEEL_INGOT", "IE_ENDER_ESSENCE", "STEEL_INGOT",
        "STEEL_INGOT", "STEEL_INGOT"};
    private static final float[] OLD = {0F, 2305060F, 99123F, 0F, 99124F};
    private static final float[] TARGET = {2200080F, 2302034F, 99123F, 2200080F, 99124F};
    private static final ItemStack FOREIGN = new ItemStack(Material.DIRT, 7);
    private String phase;
    private boolean liveRequested;

    @Override public void onEnable() {
        if (!"disposable".equals(System.getProperty("ie2.numeric.probe"))) {
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        phase = System.getProperty("ie2.numeric.phase", "");
        if (!List.of("seed", "apply", "verify").contains(phase)) {
            fail(new IllegalStateException("Unexpected numeric probe phase"));
            return;
        }
        new BukkitRunnable() {
            int attempts;
            boolean seedFixturesCreated;
            @Override public void run() {
                try {
                    require(++attempts < 480, "Native numeric storage phase timed out");
                    if (!Slimefun.getRegistryRuntimeService().getSnapshot().isInitialRegistrationFinalized()) return;
                    require(Bukkit.isPrimaryThread(), "Numeric owner fixture requires Paper main thread");
                    if (phase.equals("seed")) {
                        if (!seedFixturesCreated) {
                            createSeedFixtures();
                            seedFixturesCreated = true;
                            return;
                        }
                        // The registered preset initializes the owner on a scheduled
                        // server task, not inline with createBlock().
                        for (int index = 0; index < IDS.length; index++) {
                            var data = load(index);
                            if (data == null || !data.isDataLoaded() || data.getBlockMenu() == null
                                    || cache(index) == null) return;
                        }
                        cancel();
                        seed();
                        return;
                    }
                    var doctor = doctor();
                    // The restart performs one ordinary pass, not a live owner migration.
                    // Never silently resume or enable live repair from the verify boot.
                    if (doctor.isSweepActive() || !doctor.status().contains("refresh: checkpoint ready")) return;
                    if (!liveRequested) {
                        require(!doctor.isNumericStorageRefreshActive(),
                                "Restart unexpectedly authorized live addon repair");
                    }
                    for (int index = 0; index < IDS.length; index++) {
                        var data = load(index);
                        if (data == null || !data.isDataLoaded() || data.getBlockMenu() == null
                                || cache(index) == null) return;
                    }
                    if (phase.equals("apply") && !liveRequested) {
                        // Explicitly tick eligible historical groups while live repair is OFF.
                        for (int index = 0; index < IDS.length; index++) tick(load(index));
                        for (int index = 0; index < POSITIVE_COUNT; index++)
                            verifyUnit(index, false, read("output-" + index).getAmount(), true);
                        verifyZeroReserve(ZERO_KNOWN, false, false);
                        verifyZeroReserve(ZERO_CUSTOM, false, false);
                        require(doctor.enableLiveRefresh().accepted() && doctor.isNumericStorageRefreshActive(),
                                "Explicit deferred numeric owner authorization failed");
                        liveRequested = true;
                    }
                    // Dispatch the actual registered owner ticker, not the detached bridge.
                    for (int index = 0; index < IDS.length; index++) tick(load(index));
                    if (phase.equals("apply")) {
                        for (int index = 0; index < 2; index++) {
                            if (!expectedTemplate(index, true).equals(cache(index).getItemStack())) return;
                        }
                    }
                    if (!updated(read("output-" + ZERO_KNOWN), ZERO_KNOWN)
                            .equals(load(ZERO_KNOWN).getBlockMenu().getItemInSlot(OUTPUT))) return;
                    cancel();
                    verifyAndTransfer();
                    if (phase.equals("apply"))
                        require(doctor.disableLiveRefresh().accepted(), "Could not end live upgrade window");
                    verifyDisabledOwnerRepair();
                    finish();
                } catch (Throwable failure) {
                    cancel();
                    fail(failure);
                }
            }
        }.runTaskTimer(this, 40L, 5L);
    }

    private ResourcePackDoctorService doctor() {
        return Slimefun.getItemDoctorService().getResourcePackDoctor();
    }

    private Location location(int index) {
        return new Location(Bukkit.getWorlds().getFirst(), 128 + index * 4, 100, 128);
    }

    private StorageUnit unit() {
        var definition = SlimefunItem.getById("IE_STORAGE_UNIT_2");
        require(definition instanceof StorageUnit, "Registered Storage Unit II missing");
        return (StorageUnit) definition;
    }

    private StorageCache cache(int index) {
        return unit().getCaches().get(new BlockPosition(location(index)));
    }

    private SlimefunBlockData load(int index) {
        var loc = location(index);
        loc.getChunk().addPluginChunkTicket(this);
        var blocks = Slimefun.getDatabaseManager().getBlockDataController();
        blocks.getChunkData(loc.getChunk());
        var data = blocks.getBlockDataFromCache(loc);
        if (data != null && !data.isDataLoaded()) blocks.loadBlockData(data);
        return data;
    }

    private void tick(SlimefunBlockData data) throws Exception {
        unit().getBlockTicker().tick(data.getLocation().getBlock(), unit(), data);
    }

    private void save(SlimefunBlockData data) throws Exception {
        Slimefun.getDatabaseManager().getBlockDataController().saveCurrentBlockInventoryAsync(data)
                .get(10, TimeUnit.SECONDS);
    }

    private ItemStack oldTemplate(int index) {
        var registered = SlimefunItem.getById(IDS[index]);
        require(registered != null, "Historical item is not registered: " + IDS[index]);
        var item = new ItemStack(registered.getItem().getType(), 1);
        var meta = registered.getItem().getItemMeta();
        var model = meta.getCustomModelDataComponent();
        model.setFloats(OLD[index] == 0F ? List.of() : List.of(OLD[index], 7F));
        model.setFlags(List.of(true));
        model.setStrings(List.of("keep-this-lane"));
        model.setColors(List.of(Color.fromRGB(0x126789)));
        meta.setCustomModelDataComponent(model);
        meta.getPersistentDataContainer().set(OWNER, PersistentDataType.INTEGER, index + 100);
        require(item.setItemMeta(meta), "Historical stack metadata rejected");
        return item;
    }

    private ItemStack read(String name) throws Exception {
        return ItemStack.deserializeBytes(Files.readAllBytes(getDataFolder().toPath().resolve(name + ".bin")));
    }

    private void write(String name, ItemStack item) throws Exception {
        Files.createDirectories(getDataFolder().toPath());
        Files.write(getDataFolder().toPath().resolve(name + ".bin"), item.serializeAsBytes());
    }

    private ItemStack updated(ItemStack item, int index) {
        var copy = item.clone();
        var meta = copy.getItemMeta();
        var model = meta.getCustomModelDataComponent();
        var floats = new ArrayList<>(model.getFloats());
        if (floats.isEmpty()) floats.add(TARGET[index]);
        else floats.set(0, TARGET[index]);
        model.setFloats(floats);
        meta.setCustomModelDataComponent(model);
        require(copy.setItemMeta(meta), "Expected native model update rejected");
        return copy;
    }

    private ItemStack expectedTemplate(int index, boolean refreshed) throws Exception {
        var item = read("template-" + index);
        return refreshed ? updated(item, index) : item;
    }

    private void createSeedFixtures() {
        require(unit().getInputSlots().length == 1 && unit().getInputSlots()[0] == INPUT
                && unit().getOutputSlots().length == 1 && unit().getOutputSlots()[0] == OUTPUT,
                "Paired storage slot layout differs");
        require(Slimefun.getItemTextureService().getModelData("STEEL_INGOT") == 0
                && Slimefun.getItemTextureService().getModelData("IE_ENDER_ESSENCE") == 0,
                "Fixture must begin with disabled model mappings");
        var blocks = Slimefun.getDatabaseManager().getBlockDataController();
        for (int index = 0; index < IDS.length; index++) {
            var loc = location(index);
            loc.getChunk().addPluginChunkTicket(this);
            blocks.getChunkData(loc.getChunk());
            require(blocks.getBlockDataFromCache(loc) == null, "Refusing an existing storage fixture");
            loc.getBlock().setType(unit().getItem().getType());
            var data = blocks.createBlock(loc, unit().getId());
            if (!data.isDataLoaded()) blocks.loadBlockData(data);
            Slimefun.getTickerTask().disableTicker(loc);
        }
    }

    private void seed() throws Exception {
        for (int index = 0; index < POSITIVE_COUNT; index++) {
            var data = load(index);
            require(data != null && data.isDataLoaded(), "Fresh storage data unavailable at " + index);
            var menu = data.getBlockMenu();
            var cache = cache(index);
            require(menu != null && cache != null && cache.getAmount() == 0
                    && !cache.hasBlockedTransfer() && empty(menu.getItemInSlot(INPUT))
                    && empty(menu.getItemInSlot(OUTPUT)), "Fresh storage owner is not empty at " + index);
            var original = oldTemplate(index);
            int max = original.getMaxStackSize();
            require(unit().getCapacity() >= max * 3, "Fixture capacity too small");
            for (int batch = 0; batch < 2; batch++) {
                var incoming = original.clone();
                incoming.setAmount(max);
                menu.replaceExistingItem(INPUT, incoming);
                tick(data);
                require(empty(menu.getItemInSlot(INPUT)), "Real storage ticker failed to debit historical input");
            }
            require(cache.getAmount() == max && cache.getItemStack().equals(original),
                    "Real storage ticker did not establish exact historical reserve");
            cache.setVoidExcess(true);
            data.setData("void_excess", "true");
            menu.replaceExistingItem(INPUT, FOREIGN.clone());
            write("template-" + index, cache.getItemStack());
            write("encoded-" + index, menu.getItemInSlot(TEMPLATE));
            write("output-" + index, menu.getItemInSlot(OUTPUT));
            require(menu.getItemInSlot(TEMPLATE).getItemMeta().getPersistentDataContainer()
                    .has(DISPLAY, PersistentDataType.BYTE), "Private template marker missing");
            save(data);
            verifyUnit(index, false, max, true);
        }
        seedZeroReserve(ZERO_KNOWN);
        seedZeroReserve(ZERO_CUSTOM);
        var doctor = doctor();
        require(doctor.scan("refresh", result -> {
            try {
                require(!Files.exists(Slimefun.instance().getDataFolder().toPath().resolve("resource-pack-doctor.yml")),
                        "Read-only preview authorized repair");
                for (int index = 0; index < POSITIVE_COUNT; index++)
                    verifyUnit(index, false, read("output-" + index).getAmount(), true);
                verifyZeroReserve(ZERO_KNOWN, false, true);
                verifyZeroReserve(ZERO_CUSTOM, false, true);
                require(doctor.begin("refresh", ignored -> {}).accepted(), "Explicit numeric refresh failed");
                require(doctor.status().contains("awaiting-restart"), "Restart barrier missing");
                require(!doctor.isNumericStorageRefreshActive(), "Confirmation bypassed the restart barrier");
                for (int index = 0; index < POSITIVE_COUNT; index++)
                    verifyUnit(index, false, read("output-" + index).getAmount(), true);
                verifyZeroReserve(ZERO_KNOWN, false, true);
                verifyZeroReserve(ZERO_CUSTOM, false, true);
                finish();
            } catch (Throwable failure) { fail(failure); }
        }), "Read-only numeric preview unavailable");
    }

    private void seedZeroReserve(int index) throws Exception {
        var data = load(index);
        var menu = data.getBlockMenu();
        var cache = cache(index);
        require(cache != null && cache.getAmount() == 0 && cache.getItemStack() == null
                && empty(menu.getItemInSlot(INPUT)) && empty(menu.getItemInSlot(OUTPUT)),
                "Zero-reserve fixture was not initially empty");
        var placeholder = menu.getItemInSlot(TEMPLATE).clone();
        var incoming = oldTemplate(index);
        incoming.setAmount(incoming.getMaxStackSize());
        var expected = incoming.clone();
        menu.replaceExistingItem(INPUT, incoming);
        tick(data);
        require(cache.getAmount() == 0 && empty(menu.getItemInSlot(INPUT))
                && expected.equals(menu.getItemInSlot(OUTPUT)), "Zero reserve did not arise from real output");
        // Model the persisted viewer-cleared icon with the actual initial
        // empty icon. This is not a connected-player GUI claim.
        menu.replaceExistingItem(TEMPLATE, placeholder);
        menu.markDirty();
        cache.setVoidExcess(true);
        data.setData("void_excess", "true");
        write("empty-" + index, placeholder);
        write("output-" + index, menu.getItemInSlot(OUTPUT));
        write("template-" + index, cache.getItemStack());
        save(data);
        verifyZeroReserve(index, false, true);
    }

    private void verifyZeroReserve(int index, boolean refreshed, boolean seeding) throws Exception {
        var data = load(index);
        var menu = data.getBlockMenu();
        var cache = cache(index);
        require(cache != null && !cache.hasBlockedTransfer(), "Zero-reserve owner unavailable");
        require(cache.getAmount() == 0 && "0".equals(data.getData("stored_amount")),
                "Zero ledger changed");
        require(cache.getLimit() == unit().getCapacity() && cache.getVoidExcess()
                && "true".equals(data.getData("void_excess")), "Zero-reserve policy changed");
        require(seeding ? read("template-" + index).equals(cache.getItemStack())
                : cache.getItemStack() == null, "Zero-reserve cache identity was invented or rewritten");
        ItemStack savedIcon = read("empty-" + index);
        ItemStack actualIcon = menu.getItemInSlot(TEMPLATE);
        require(savedIcon.equals(actualIcon),
                "Empty display was replaced at " + index + "; expected marker="
                + savedIcon.getItemMeta().getPersistentDataContainer().get(DISPLAY, PersistentDataType.BYTE)
                + "; actual marker=" + (empty(actualIcon) ? null
                    : actualIcon.getItemMeta().getPersistentDataContainer().get(DISPLAY, PersistentDataType.BYTE)));
        require(java.util.Arrays.equals(savedIcon.serializeAsBytes(), actualIcon.serializeAsBytes()),
                "Empty display bytes changed at " + index);
        var expected = read("output-" + index);
        if (refreshed) expected = updated(expected, index);
        require(expected.equals(menu.getItemInSlot(OUTPUT)), "Zero-reserve output changed unexpectedly");
        require(empty(menu.getItemInSlot(INPUT)), "Zero-reserve input changed");
    }

    private void verifyUnit(int index, boolean refreshed, int reserve, boolean foreign) throws Exception {
        var data = load(index);
        require(data != null && data.isDataLoaded(), "Storage owner not restored");
        var cache = cache(index);
        BlockMenu menu = data.getBlockMenu();
        require(cache != null && menu != null && !cache.hasBlockedTransfer(), "Storage quarantined or unavailable");
        var template = expectedTemplate(index, refreshed);
        var encoded = read("encoded-" + index);
        var output = read("output-" + index);
        if (refreshed) {
            encoded = updated(encoded, index);
            output = updated(output, index);
        }
        require(template.equals(cache.getItemStack()), "Cache identity mismatch at " + index);
        require(encoded.equals(menu.getItemInSlot(TEMPLATE)), "Private marker/template changed at " + index);
        require(output.equals(menu.getItemInSlot(OUTPUT)), "Physical output identity or quantity changed at " + index);
        require(foreign ? FOREIGN.equals(menu.getItemInSlot(INPUT)) : empty(menu.getItemInSlot(INPUT)),
                "Physical input changed unexpectedly at " + index);
        require(cache.getAmount() == reserve && Integer.toString(reserve).equals(data.getData("stored_amount")),
                "Reserve ledger changed at " + index);
        require(cache.getVoidExcess() && "true".equals(data.getData("void_excess"))
                && cache.getLimit() == unit().getCapacity(), "Void policy or capacity changed");
    }

    private void verifyAndTransfer() throws Exception {
        require(Slimefun.getItemTextureService().getModelData("STEEL_INGOT") == (int) TARGET[0]
                && Slimefun.getItemTextureService().getModelData("IE_ENDER_ESSENCE") == (int) TARGET[1],
                "Paired runtime models did not activate after restart");
        for (int index = 0; index < POSITIVE_COUNT; index++) {
            int max = read("output-" + index).getAmount();
            verifyUnit(index, index < 2, max + (phase.equals("verify") && index == 0 ? 2 : 0),
                    !phase.equals("verify") || index != 0);
        }
        if (phase.equals("apply")) {
            var data = load(0);
            var menu = data.getBlockMenu();
            int max = read("output-0").getAmount();
            // Explicit fixture removal of one output, then the actual ticker
            // must refill one item with precisely one reserve debit.
            var partial = menu.getItemInSlot(OUTPUT).clone();
            partial.setAmount(max - 1);
            menu.replaceExistingItem(OUTPUT, partial);
            tick(data);
            verifyUnit(0, true, max - 1, true);
            // The unrelated DIRT buffer is intentionally removed by the
            // fixture; three new canonical items enter through normal input.
            var incoming = expectedTemplate(0, true);
            incoming.setAmount(3);
            menu.replaceExistingItem(INPUT, incoming);
            tick(data);
            verifyUnit(0, true, max + 2, false);
            save(data);
        }
        for (int index = 0; index < POSITIVE_COUNT; index++) {
            var data = load(index);
            save(data);
            tick(data);
            int max = read("output-" + index).getAmount();
            verifyUnit(index, index < 2, max + (index == 0 ? 2 : 0), index != 0);
        }
        for (int index : new int[]{ZERO_KNOWN, ZERO_CUSTOM}) {
            verifyZeroReserve(index, index == ZERO_KNOWN, false);
            save(load(index));
            tick(load(index));
            verifyZeroReserve(index, index == ZERO_KNOWN, false);
        }
        // Both known migration groups require their exact before-images.
        Path journal = doctor().backupPath().resolve("items.tsv");
        List<String> identities = Files.readAllLines(journal).stream()
                .map(line -> new String(Base64.getDecoder().decode(line.split("\\t", 2)[0]), StandardCharsets.UTF_8))
                .toList();
        for (int index = 0; index < 2; index++) {
            String prefix = "BLOCK_INVENTORY:" + load(index).getKey() + ":";
            require(identities.contains(prefix + TEMPLATE) && identities.contains(prefix + OUTPUT),
                    "Storage group before-images missing");
        }
        String custom = "BLOCK_INVENTORY:" + load(2).getKey() + ":";
        require(!identities.contains(custom + TEMPLATE) && !identities.contains(custom + OUTPUT),
                "Unknown custom storage model was journaled for mutation");
        String zero = "BLOCK_INVENTORY:" + load(ZERO_KNOWN).getKey() + ":";
        require(identities.contains(zero + OUTPUT) && !identities.contains(zero + TEMPLATE)
                && !identities.contains(zero + INPUT), "Zero reserve journal did not isolate physical output");
        String zeroCustom = "BLOCK_INVENTORY:" + load(ZERO_CUSTOM).getKey() + ":";
        require(!identities.contains(zeroCustom + OUTPUT) && !identities.contains(zeroCustom + TEMPLATE),
                "Unknown zero-reserve custom model was journaled");
        if (phase.equals("verify")) {
            var data = load(ZERO_KNOWN);
            var menu = data.getBlockMenu();
            var canonical = updated(read("output-" + ZERO_KNOWN), ZERO_KNOWN);
            var remainder = canonical.clone();
            remainder.setAmount(canonical.getAmount() - 1);
            menu.replaceExistingItem(OUTPUT, remainder);
            var incoming = canonical.clone();
            incoming.setAmount(1);
            menu.replaceExistingItem(INPUT, incoming);
            tick(data);
            require(cache(ZERO_KNOWN).getAmount() == 0 && "0".equals(data.getData("stored_amount"))
                    && empty(menu.getItemInSlot(INPUT)) && canonical.equals(menu.getItemInSlot(OUTPUT)),
                    "Zero-reserve native input/refill conservation failed");
            save(data);
        }
    }

    /** A deliberately reintroduced eligible output must remain unchanged after OFF and restart. */
    private void verifyDisabledOwnerRepair() throws Exception {
        var doctor = doctor();
        require(!doctor.isNumericStorageRefreshActive() && !doctor.isSweepActive(),
                "Numeric repair remained authorized outside the explicit upgrade window");
        Path journal = doctor.backupPath().resolve("items.tsv");
        byte[] before = Files.readAllBytes(journal);
        var data = load(ZERO_KNOWN);
        var menu = data.getBlockMenu();
        var current = menu.getItemInSlot(OUTPUT).clone();
        var historical = read("output-" + ZERO_KNOWN);
        require(!current.equals(historical), "OFF control must exercise an eligible historical model");
        menu.replaceExistingItem(OUTPUT, historical.clone());
        tick(data);
        require(java.util.Arrays.equals(historical.serializeAsBytes(),
                menu.getItemInSlot(OUTPUT).serializeAsBytes()), "OFF ticker changed eligible historical output");
        require(cache(ZERO_KNOWN).getAmount() == 0 && "0".equals(data.getData("stored_amount")),
                "OFF control changed the reserve");
        require(java.util.Arrays.equals(before, Files.readAllBytes(journal)),
                "OFF ticker appended migration evidence");
        // Restore only the fixture's deliberate injection, never a production rollback.
        menu.replaceExistingItem(OUTPUT, current);
        save(data);
    }

    private static boolean empty(ItemStack item) { return item == null || item.getType().isAir(); }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private void finish() throws Exception {
        Files.createDirectories(getDataFolder().toPath());
        Files.writeString(getDataFolder().toPath().resolve("results-" + phase + ".txt"),
                "PASS " + phase + ": native IE2 numeric occupied-output migration, positive and zero reserve, marker, foreign input, custom models and restart\nfailures: 0\n");
        Bukkit.shutdown();
    }

    private void fail(Throwable failure) {
        getLogger().log(java.util.logging.Level.SEVERE, "Native numeric storage failed", failure);
        try {
            Files.createDirectories(getDataFolder().toPath());
            Files.writeString(getDataFolder().toPath().resolve("results-" + phase + ".txt"),
                    "FAIL " + phase + ": " + failure + "\nfailures: 1\n");
        } catch (Exception ignored) {}
        Bukkit.shutdown();
    }
}
