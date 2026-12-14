package verification;

import io.github.thebusybiscuit.slimefun4.api.SlimefunAddon;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import kotlin.Pair;
import me.mrCookieSlime.CSCoreLibPlugin.general.Inventory.ClickAction;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import net.guizhanss.infinityexpansion2.implementation.items.mobsim.MobDataInfuser;
import net.guizhanss.infinityexpansion2.utils.storage.StoredBlockLookup;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.GameMode;
import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.scheduler.BukkitRunnable;
import java.lang.reflect.Proxy;
import java.util.UUID;
import net.guizhanss.infinityexpansion2.api.InfinityExpansion2API;
import net.guizhanss.infinityexpansion2.api.mobsim.MobDataCardProps;
import net.guizhanss.infinityexpansion2.core.migration.LegacyItemMigrator;
import net.guizhanss.infinityexpansion2.implementation.items.mobsim.MobDataCard;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.inventory.Inventory;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;

/** Isolated native Paper assertions; never install on a live server (the probe stops the JVM). */
public final class NativeMobCardRefreshProbe extends JavaPlugin implements SlimefunAddon {
    private static final NamespacedKey SF = new NamespacedKey("slimefun", "slimefun_item");
    private static final NamespacedKey MOB = new NamespacedKey("infinityexpansion2", "mob_data_id");
    private static final NamespacedKey OWNER = new NamespacedKey("probe", "owner");
    private static final NamespacedKey BYTES = new NamespacedKey("probe", "bytes");
    private static final Component EXTRA = Component.text("Owner's extra lore", NamedTextColor.GOLD)
        .hoverEvent(HoverEvent.showText(Component.text("Keep rich components")));
    private final List<String> results = new ArrayList<>();
    private int failures;
    private int assertions;
    private Method refresh;

    @Override public JavaPlugin getJavaPlugin() { return this; }
    @Override public String getBugTrackerURL() { return null; }

    @Override public void onEnable() {
        try {
            register("probe_api_hostile", null);
            register("probe_api_neutral", "NEUTRAL");
            register("probe_api_boss", "BOSS");
            refresh = Arrays.stream(MobDataCard.Companion.getClass().getMethods())
                .filter(m -> m.getName().startsWith("refreshAppearance") && m.getParameterCount() == 1)
                .findFirst().orElseThrow();
            Bukkit.getScheduler().runTaskLater(this, this::runProbe, 40L);
        } catch (Throwable failure) {
            fail("probe setup", failure);
            Bukkit.getScheduler().runTask(this, this::finish);
        }
    }

    private void register(String id, String category) throws Exception {
        ItemStack[] recipe = new ItemStack[9];
        recipe[0] = new ItemStack(Material.DIRT);
        recipe[4] = SlimefunItem.getById("IE_MOB_DATA_CARD_EMPTY").getItem().clone();
        MobDataCardProps props = new MobDataCardProps(id, id, new ItemStack(Material.IRON_CHESTPLATE),
            75, 1, List.of(new Pair<>(new ItemStack(Material.DIRT), 1.0)), recipe);
        if (category == null) {
            InfinityExpansion2API.registerMobDataCard(props, this);
        } else {
            Class<?> groups = Class.forName("net.guizhanss.infinityexpansion2.implementation.guide.MobDataCardGuideGroup");
            Object group = Arrays.stream(groups.getEnumConstants()).filter(e -> e.toString().equals(category)).findFirst().orElseThrow();
            Method register = Arrays.stream(InfinityExpansion2API.class.getMethods())
                .filter(m -> m.getName().startsWith("registerMobDataCard") && m.getParameterCount() == 3)
                .findFirst().orElseThrow();
            register.invoke(InfinityExpansion2API.INSTANCE, props, this, group);
        }
    }

    private void runProbe() {
        if (Boolean.getBoolean("ie2.card.history.seed")) {
            run("published addon saves historical cards in real chest", this::seedHistoricalChest);
            finish();
            return;
        }
        if (Boolean.getBoolean("ie2.card.model.mapping.probe")) {
            if (Boolean.getBoolean("ie2.card.history.verify")) {
                run("published addon cards survive candidate restart with exact native bytes", this::verifyHistoricalChest);
            }
            runModelMappingProbe();
            startPhysicalInfuserProbe();
            return;
        }
        run("registered guide and crafted output categories", () -> {
            Class<?> registry = Class.forName("net.guizhanss.infinityexpansion2.core.IERegistry");
            Map<?, ?> cards = (Map<?, ?>) registry.getMethod("getMobDataCards").invoke(registry.getField("INSTANCE").get(null));
            Class<?> groups = Class.forName("net.guizhanss.infinityexpansion2.implementation.guide.MobDataCardGuideGroups");
            Object groupResolver = groups.getField("INSTANCE").get(null);
            Method configured = Arrays.stream(MobDataCard.class.getMethods()).filter(m -> m.getName().startsWith("getGuideGroup")).findFirst().orElseThrow();
            int checked = 0;
            for (Object entry : cards.keySet()) {
                String id = entry.toString();
                if (id.isEmpty()) continue;
                MobDataCard card = MobDataCard.Companion.getMobDataCard(id);
                check(card != null, "registered card " + id);
                Object group = configured.invoke(card);
                if (group == null) group = groups.getMethod("defaultGroup", String.class).invoke(groupResolver, id);
                Material material = (Material) group.getClass().getMethod("getMaterial").invoke(group);
                if (card.getItem().getType().name().endsWith("_CHESTPLATE")) {
                    check(card.getItem().getType() == material, id + " guide category");
                    check(card.getRecipeOutput().getType() == material, id + " output category");
                }
                check(card.getItem().getItemMeta().hasDisplayName(), id + " card name");
                check(card.getItem().getItemMeta().lore() != null && !card.getItem().getItemMeta().lore().isEmpty(), id + " mob label");
                checked++;
            }
            check(checked > 60, "sufficient registered cards: " + checked);
            results.add("Registered cards checked: " + checked);
        });
        run("API addon wrong iron icon normalizes hostile guide and output", () -> category("probe_api_hostile", Material.DIAMOND_CHESTPLATE));
        run("explicit internal neutral category normalizes guide and output", () -> category("probe_api_neutral", Material.COPPER_CHESTPLATE));
        run("explicit internal boss category normalizes guide and output", () -> category("probe_api_boss", Material.NETHERITE_CHESTPLATE));
        run("config guide-group override controls guide and output", () -> category("probe_config_neutral", Material.COPPER_CHESTPLATE));
        for (boolean generic : new boolean[]{true, false}) {
            run((generic ? "generic" : "variant") + " card identity and metadata", () -> {
                ItemStack source = stale("zombie", Material.IRON_CHESTPLATE, generic);
                source.setAmount(23);
                ItemMeta meta = source.getItemMeta();
                meta.lore(List.of(Component.text("Zombie"), EXTRA));
                meta.addEnchant(Enchantment.UNBREAKING, 3, true);
                meta.setUnbreakable(true);
                source.setItemMeta(meta);
                ItemStack before = source.clone();
                ItemStack updated = refresh(source);
                preserved(source, updated, Material.DIAMOND_CHESTPLATE);
                check(updated.getItemMeta().getEnchantLevel(Enchantment.UNBREAKING) == 3, "enchantment retained");
                check(updated.getItemMeta().isUnbreakable(), "unbreakable retained");
                check(updated.getItemMeta().lore().get(1).equals(EXTRA), "extra rich lore retained");
                check(source.equals(before), "source unchanged");
                check(refresh(updated) == null, "idempotent");
            });
        }
        run("stack64 blank carpet uses category and retains capacity", () -> {
            ItemStack source = stale("enderman", Material.BLUE_CARPET, true);
            source.setAmount(64);
            ItemMeta meta = source.getItemMeta();
            meta.displayName(Component.empty());
            meta.lore(List.of(Component.empty(), EXTRA));
            source.setItemMeta(meta);
            ItemStack updated = refresh(source);
            preserved(source, updated, Material.COPPER_CHESTPLATE);
            check(updated.getMaxStackSize() == 64, "effective stack capacity retained");
            check(updated.getItemMeta().lore().get(1).equals(EXTRA), "carpet extra lore retained");
            check(!updated.getItemMeta().displayName().equals(Component.empty()), "card title filled");
            check(refresh(updated) == null, "carpet idempotent");
        });
        run("custom item model preserved", () -> {
            ItemStack source = stale("zombie", Material.IRON_CHESTPLATE, true);
            ItemMeta meta = source.getItemMeta();
            meta.setItemModel(new NamespacedKey("probe", "custom_card"));
            source.setItemMeta(meta);
            ItemStack before = source.clone();
            check(refresh(source) == null, "custom model no-op");
            check(source.equals(before), "custom model source unchanged");
        });
        run("custom model data preserved", () -> {
            ItemStack source = stale("zombie", Material.IRON_CHESTPLATE, true);
            ItemMeta meta = source.getItemMeta();
            CustomModelDataComponent model = meta.getCustomModelDataComponent();
            model.setStrings(List.of("custom-card"));
            model.setFloats(List.of(1234.5F));
            meta.setCustomModelDataComponent(model);
            source.setItemMeta(meta);
            check(refresh(source) == null, "custom model component no-op");
        });
        run("player title and custom label retained while category changes", () -> {
            ItemStack source = stale("zombie", Material.IRON_CHESTPLATE, true);
            ItemMeta meta = source.getItemMeta();
            Component name = Component.text("Jason's card", NamedTextColor.AQUA);
            Component label = Component.text("Custom monster label", NamedTextColor.GREEN);
            meta.displayName(name);
            meta.lore(List.of(label, EXTRA));
            source.setItemMeta(meta);
            ItemStack updated = refresh(source);
            preserved(source, updated, Material.DIAMOND_CHESTPLATE);
            check(updated.getItemMeta().displayName().equals(name), "player title preserved");
            check(updated.getItemMeta().lore().equals(List.of(label, EXTRA)), "custom lore preserved");
        });
        run("fixed modern item name is not shadowed by a generic title", () -> {
            ItemStack source = stale("zombie", Material.IRON_CHESTPLATE, true);
            ItemMeta meta = source.getItemMeta();
            Component fixed = Component.text("Fixed custom simulator", NamedTextColor.AQUA);
            meta.displayName(null);
            meta.itemName(fixed);
            source.setItemMeta(meta);
            ItemStack updated = refresh(source);
            preserved(source, updated, Material.DIAMOND_CHESTPLATE);
            check(!updated.getItemMeta().hasDisplayName(), "no added display name shadows fixed name");
            check(updated.getItemMeta().itemName().equals(fixed), "fixed item name preserved");
            check(refresh(updated) == null, "fixed name idempotent");
        });
        run("interactive canonical-looking title and label survive", () -> {
            ItemStack source = stale("zombie", Material.IRON_CHESTPLATE, true);
            ItemMeta meta = source.getItemMeta();
            Component name = Component.text("Mob Data Card").hoverEvent(HoverEvent.showText(Component.text("Owner note")));
            Component label = Component.text("Zombie").insertion("owner-label");
            meta.displayName(name);
            meta.lore(List.of(label, EXTRA));
            source.setItemMeta(meta);
            ItemStack updated = refresh(source);
            preserved(source, updated, Material.DIAMOND_CHESTPLATE);
            check(updated.getItemMeta().displayName().equals(name), "interactive title preserved");
            check(updated.getItemMeta().lore().equals(List.of(label, EXTRA)), "interactive mob label preserved");
            check(refresh(updated) == null, "interactive components idempotent");
        });
        run("existing generic card modernization preserves label and custom metadata", () -> {
            ItemStack source = stale("zombie", Material.IRON_CHESTPLATE, true);
            source.setAmount(17);
            ItemMeta meta = source.getItemMeta();
            Component customName = Component.text("Jason's simulator", NamedTextColor.AQUA);
            meta.displayName(customName);
            List<Component> originalLore = new ArrayList<>(meta.lore());
            originalLore.add(EXTRA);
            meta.lore(originalLore);
            source.setItemMeta(meta);
            LegacyItemMigrator migrator = new LegacyItemMigrator();
            LegacyItemMigrator.Result result = migrator.migrate(source, true);
            check(result != null && result.getChanged(), "modernization reports change");
            ItemStack updated = result.getItem();
            preserved(source, updated, Material.DIAMOND_CHESTPLATE);
            check(updated.getItemMeta().displayName().equals(customName), "modernization custom name");
            check(updated.getItemMeta().lore().equals(originalLore), "modernization retains mob label and extra lore");
            check(!migrator.migrate(updated, true).getChanged(), "modernization idempotent");
        });
        run("historical carrier with recognized numeric artwork is conservatively preserved", () -> {
            ItemStack source = stale("zombie", Material.IRON_CHESTPLATE, true);
            ItemMeta meta = source.getItemMeta();
            var model = meta.getCustomModelDataComponent();
            model.setFloats(List.of(2302142.0F));
            meta.setCustomModelDataComponent(model);
            check(source.setItemMeta(meta), "modeled historic fixture metadata accepted");
            byte[] before = source.serializeAsBytes();
            check(refresh(source) == null, "numeric artwork must not implicitly authorize carrier conversion");
            check(Arrays.equals(before, source.serializeAsBytes()), "modeled historical source unchanged");
        });
        run("current registered template is a no-op", () -> check(refresh(template("zombie")) == null, "current no-op"));
        run("vanilla chestplate is a no-op", () -> check(refresh(new ItemStack(Material.IRON_CHESTPLATE)) == null, "vanilla no-op"));
        run("mob-only metadata cannot refresh a vanilla item", () -> {
            ItemStack source = new ItemStack(Material.IRON_CHESTPLATE);
            set(source, MOB, "zombie");check(refresh(source) == null, "missing Slimefun ID no-op");
        });
        run("different Slimefun item with a mob field is a no-op", () -> {
            ItemStack source = stale("zombie", Material.IRON_CHESTPLATE, true);
            set(source, SF, "ELECTRIC_MOTOR");check(refresh(source) == null, "different Slimefun item no-op");
        });
        run("missing mob ID is a no-op", () -> {
            ItemStack source = stale("zombie", Material.IRON_CHESTPLATE, true);
            ItemMeta meta = source.getItemMeta();meta.getPersistentDataContainer().remove(MOB);source.setItemMeta(meta);
            check(refresh(source) == null, "missing ID no-op");
        });
        run("unknown mob ID is a no-op", () -> {
            ItemStack source = stale("zombie", Material.IRON_CHESTPLATE, true);
            set(source, MOB, "probe_unknown");check(refresh(source) == null, "unknown mob no-op");
        });
        run("mismatched variant and mob ID is a no-op", () -> {
            ItemStack source = stale("zombie", Material.IRON_CHESTPLATE, false);
            set(source, MOB, "enderman");check(refresh(source) == null, "mismatched variant no-op");
        });
        run("legacy IE1 alias is a no-op", () -> {
            ItemStack source = stale("enderman", Material.IRON_CHESTPLATE, false);
            set(source, SF, "ENDERMEN_DATA_CARD");
            check(SlimefunItem.getByItem(source) instanceof MobDataCard, "legacy alias actually resolves to a card");
            check(refresh(source) == null, "legacy alias no-op");
            check(source.getItemMeta().getPersistentDataContainer().get(SF, PersistentDataType.STRING).equals("ENDERMEN_DATA_CARD"), "legacy identity unchanged");
        });
        finish();
    }

    private static final String[] HISTORY_IDS = {"cow", "bee", "zombie", "wither", "pig", "sheep"};

    private Block historicalChestBlock() {
        World world = Bukkit.getWorlds().getFirst();
        return world.getBlockAt(0, world.getMaxHeight() - 8, 0);
    }

    private void seedHistoricalChest() throws Exception {
        Block block = historicalChestBlock();
        check(block.getType().isAir(), "isolated historical chest location");
        block.setType(Material.CHEST);
        Inventory inventory = ((Chest) block.getState()).getBlockInventory();
        for (int i = 0; i < HISTORY_IDS.length; i++) {
            String id = HISTORY_IDS[i];
            MobDataCard card = Objects.requireNonNull(MobDataCard.Companion.getMobDataCard(id));
            ItemStack output = card.getRecipeOutput();
            check(id.equals(MobDataCard.Companion.getMobDataId(output)), id + " published recipe mob PDC");
            check(SlimefunItem.getByItem(output) instanceof MobDataCard, id + " published recipe recognized");
            inventory.setItem(i, output);
            inventory.setItem(i + 9, card.getItem());
        }
        // An additional owner-customized card is derived from the actual published
        // output rather than from the candidate's new constructor.
        ItemStack old = Objects.requireNonNull(inventory.getItem(0));
        ItemStack custom = new ItemStack(old.getType(), old.getAmount());
        ItemMeta meta = old.getItemMeta();
        meta.getPersistentDataContainer().set(OWNER, PersistentDataType.LONG, 9000000001L);
        meta.getPersistentDataContainer().set(BYTES, PersistentDataType.BYTE_ARRAY, new byte[]{-1, 0, 42, 127});
        meta.lore(List.of(Component.text("Cow"), EXTRA));
        check(custom.setItemMeta(meta), "historical owner metadata accepted");
        inventory.setItem(18, custom);
        inventory.setItem(26, new ItemStack(Material.DIAMOND, 37));
        getDataFolder().mkdirs();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            Files.write(getDataFolder().toPath().resolve("historical-slot-" + slot + ".bin"),
                item == null || item.getType().isAir() ? new byte[0] : item.serializeAsBytes());
        }
        block.getWorld().save();
    }

    private void verifyHistoricalChest() throws Exception {
        Block block = historicalChestBlock();
        check(block.getType() == Material.CHEST, "historical chest persisted");
        Inventory inventory = ((Chest) block.getState()).getBlockInventory();
        check(inventory.getSize() == 27, "historical inventory size");
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            byte[] expected = Files.readAllBytes(getDataFolder().toPath().resolve("historical-slot-" + slot + ".bin"));
            byte[] actual = item == null || item.getType().isAir() ? new byte[0] : item.serializeAsBytes();
            check(Arrays.equals(expected, actual), "historical slot " + slot + " exact bytes");
            if (expected.length == 0 || slot == 26) continue;
            String id = slot == 18 ? "cow" : HISTORY_IDS[slot % 9];
            check(id.equals(MobDataCard.Companion.getMobDataId(item)), id + " historical mob identity");
            check(SlimefunItem.getByItem(item) instanceof MobDataCard, id + " historical registry recognition");
            // Read-only exercise of appearance refresh; it may refuse old model
            // data as custom artwork. Never rewrite or erase historical metadata.
            ItemStack updated = refresh(item);
            if (updated != null) {
                check(updated.getAmount() == item.getAmount(), id + " historical refresh quantity");
                check(updated.getItemMeta().getPersistentDataContainer().equals(item.getItemMeta().getPersistentDataContainer()),
                    id + " historical refresh PDC");
            }
            check(Arrays.equals(expected, item.serializeAsBytes()), id + " historical source unchanged");
        }
        check(inventory.getItem(26).getAmount() == 37, "unrelated item amount retained");
    }

    private void runModelMappingProbe() {
        // The runner explicitly seeds these mappings in a new server directory.
        // This exercises actual core texture application and IE2 recipe registration,
        // not the default-install policy or client rendering.
        run("configured variant models survive generic crafted identity and registered recipes", () -> {
            check(Slimefun.getItemTextureService().getModelData("IE_MOB_DATA_CARD") == 2303000,
                    "generic fixture model is active");
            verifyMappedCard("cow", Material.IRON_CHESTPLATE, 2302106, 2302106);
            verifyMappedCard("bee", Material.COPPER_CHESTPLATE, 2302100, 2302100);
            verifyMappedCard("zombie", Material.DIAMOND_CHESTPLATE, 2302142, 2302142);
            verifyMappedCard("wither", Material.NETHERITE_CHESTPLATE, 2302138, 2302138);
            // Historical generic-only mapping remains the fallback for zero or
            // absent variant overrides, rather than introducing a new model ID.
            verifyMappedCard("pig", Material.IRON_CHESTPLATE, 0, 2303000);
            verifyMappedCard("sheep", Material.IRON_CHESTPLATE, 0, 2303000);
        });
        run("configured variant overrides only first float and retains other model components", () -> {
            ItemStack source = new ItemStack(Material.DIAMOND_CHESTPLATE);
            ItemMeta meta = source.getItemMeta();
            CustomModelDataComponent model = meta.getCustomModelDataComponent();
            model.setFloats(List.of(123.0F, 9.5F));
            model.setFlags(List.of(true, false));
            model.setStrings(List.of("owner-model"));
            meta.setCustomModelDataComponent(model);
            source.setItemMeta(meta);
            byte[] before = source.serializeAsBytes();
            ItemStack output = MobDataCard.Companion.buildOutputItem("zombie", "Zombie", source);
            verifyOutputIdentity(output, "zombie", Material.DIAMOND_CHESTPLATE, 2302142);
            CustomModelDataComponent actual = output.getItemMeta().getCustomModelDataComponent();
            check(actual.getFloats().equals(List.of(2302142.0F, 9.5F)), "additional float preserved");
            check(actual.getFlags().equals(List.of(true, false)), "model flags preserved");
            check(actual.getStrings().equals(List.of("owner-model")), "model strings preserved");
            check(Arrays.equals(before, source.serializeAsBytes()), "original supplied texture unchanged");
        });
        run("custom generic mapping remains authoritative for detached crafted card", () -> {
            // Disposable in-memory fixture only; do not save the mapping
            // or rebuild the already-registered recipe templates.
            var service = Slimefun.getItemTextureService();
            var field = service.getClass().getDeclaredField("config");
            field.setAccessible(true);
            var config = field.get(service);
            var mappings = (org.bukkit.configuration.file.FileConfiguration)
                config.getClass().getMethod("getConfiguration").invoke(config);
            String generic = "IE_MOB_DATA_CARD";
            Object original = mappings.get(generic);
            check(service.getModelData(generic) == 2303000, "original generic fixture mapping");
            var card = MobDataCard.Companion.getMobDataCard("zombie");
            check(card != null, "registered zombie guide");
            byte[] guideBefore = card.getItem().serializeAsBytes();
            try {
                mappings.set(generic, 991234);
                check(service.getModelData(generic) == 991234, "custom generic fixture override");
                var source = new ItemStack(Material.DIAMOND_CHESTPLATE);
                var meta = source.getItemMeta();
                var component = meta.getCustomModelDataComponent();
                component.setFloats(List.of(123.0F, 19.5F));
                component.setStrings(List.of("owner-tail"));
                meta.setCustomModelDataComponent(component);
                source.setItemMeta(meta);
                byte[] sourceBefore = source.serializeAsBytes();
                var output = MobDataCard.Companion.buildOutputItem("zombie", "Zombie", source);
                verifyOutputIdentity(output, "zombie", Material.DIAMOND_CHESTPLATE, 991234);
                verifyOutputIdentity(output.clone(), "zombie", Material.DIAMOND_CHESTPLATE, 991234);
                verifyOutputIdentity(ItemStack.deserializeBytes(output.serializeAsBytes()),
                    "zombie", Material.DIAMOND_CHESTPLATE, 991234);
                var actual = output.getItemMeta().getCustomModelDataComponent();
                check(actual.getFloats().equals(List.of(991234.0F, 19.5F)), "custom model and tail preserved");
                check(actual.getStrings().equals(List.of("owner-tail")), "custom model strings preserved");
                check(Arrays.equals(sourceBefore, source.serializeAsBytes()), "custom fixture source unchanged");
                check(Arrays.equals(guideBefore, card.getItem().serializeAsBytes()), "guide unchanged by custom construction");
            } finally {
                mappings.set(generic, original);
            }
            check(service.getModelData(generic) == 2303000, "generic fixture mapping restored");
        });
    }

    // Run the actual registered craft-button callback against a persisted native
    // block menu, not the private craft method or a simulated inventory. The
    // player interface is a permissive proxy, not a connected Minecraft client.
    private void startPhysicalInfuserProbe() {
        try {
            var registered = SlimefunItem.getById("IE_MOB_DATA_INFUSER");
            check(registered instanceof MobDataInfuser, "real infuser registered");
            MobDataInfuser infuser = (MobDataInfuser) registered;
            Location loc = new Location(Bukkit.getWorlds().getFirst(), 16, 100, 16);
            loc.getChunk().load();
            check(!StoredBlockLookup.hasBlockInfo(loc), "fresh isolated infuser location");
            loc.getBlock().setType(infuser.getItem().getType());
            var controller = Slimefun.getDatabaseManager().getBlockDataController();
            var data = controller.createBlock(loc, infuser.getId());
            if (!data.isDataLoaded()) controller.loadBlockData(data);
            new BukkitRunnable() {
                private int attempts;
                @Override public void run() {
                    try {
                        BlockMenu menu = StoredBlockLookup.getInventory(loc);
                        if (menu == null) {
                            if (++attempts < 100) return;
                            throw new AssertionError("persisted infuser menu did not load");
                        }
                        cancel();
                        NativeMobCardRefreshProbe.this.run("native infuser registered click conserves input energy and output model",
                            () -> verifyInfuserClick(infuser, loc, menu));
                        if (Boolean.getBoolean("ie2.card.connected.probe") && failures == 0) {
                            startConnectedInfuser(infuser, loc, menu);
                        } else finish();
                    } catch (Throwable failure) {
                        cancel();
                        fail("physical infuser setup", failure);
                        finish();
                    }
                }
            }.runTaskTimer(this, 1L, 2L);
        } catch (Throwable failure) {
            fail("physical infuser setup", failure);
            finish();
        }
    }

    // Additional network-driven scenario; no direct handler invocation in
    // this path. The client sends ordinary window_click packets to Paper.
    private void startConnectedInfuser(MobDataInfuser infuser, Location loc, BlockMenu menu) throws Exception {
        getDataFolder().mkdirs();
        var fixture = new ConnectedInfuser(infuser, loc, menu);
        Bukkit.getPluginManager().registerEvents(fixture, this);
        Files.writeString(getDataFolder().toPath().resolve("connected-ready.txt"), "READY\n");
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!fixture.finished) fixture.abort(new AssertionError("Connected infuser deadline"));
        }, 1800L);
    }

    private final class ConnectedInfuser implements Listener {
        private final MobDataInfuser infuser;
        private final Location loc;
        private final BlockMenu menu;
        private final int[] slots;
        private final int output, button, cost;
        private final ItemStack[] ingredients;
        private final ItemStack template;
        private final byte[] templateBytes;
        private final ItemStack obstruction = new ItemStack(Material.DIAMOND, 64);
        private Player player;
        private int phase;
        private boolean awaiting, finished;
        private byte[] successfulOutput;

        ConnectedInfuser(MobDataInfuser infuser, Location loc, BlockMenu menu) {
            this.infuser = infuser;
            this.loc = loc;
            this.menu = menu;
            slots = craftingSlots(infuser, "getInputSlots");
            int[] outputs = craftingSlots(infuser, "getOutputSlots");
            check(outputs.length == 1 && slots.length == 9, "connected native layout");
            output = outputs[0];
            button = infuser.getCraftSlot();
            cost = infuser.getEnergyConsumptionPerAction();
            var recipe = infuser.getRecipes().stream()
                .filter(r -> "cow".equals(MobDataCard.Companion.getMobDataId(r.getOutput())))
                .findFirst().orElseThrow();
            ingredients = Arrays.stream(recipe.getInput()).map(NativeMobCardRefreshProbe::detached).toArray(ItemStack[]::new);
            template = recipe.getOutput();
            templateBytes = template.serializeAsBytes();
            check(cost > 0, "connected positive charge");
        }

        @EventHandler
        public void join(PlayerJoinEvent event) {
            Player joining = event.getPlayer();
            if (player != null || !joining.getName().equals("IE2CardProbe") || joining.getAddress() == null
                    || !joining.getAddress().getAddress().isLoopbackAddress()) {
                joining.kickPlayer("Disposable loopback fixture only");
                return;
            }
            player = joining;
            player.setOp(true);
            player.setGameMode(GameMode.SURVIVAL);
            player.setInvulnerable(true);
            player.setGravity(false);
            player.teleport(loc.clone().add(0.5, 0, 2.5));
            Bukkit.getScheduler().runTaskLater(NativeMobCardRefreshProbe.this, () -> {
                try {
                    check(player.isOnline(), "real player online");
                    for (int i = 0; i < slots.length; i++) menu.replaceExistingItem(slots[i], detached(ingredients[i]));
                    menu.replaceExistingItem(output, null);
                    infuser.setCharge(loc, 0L);
                    menu.open(player);
                    Bukkit.getScheduler().runTaskLater(NativeMobCardRefreshProbe.this, this::signal, 10L);
                } catch (Throwable failure) { abort(failure); }
            }, 20L);
        }

        private void signal() {
            try {
                check(player.isOnline() && player.getOpenInventory().getTopInventory().getHolder() == menu,
                    "real player viewing authoritative block menu");
                check(!awaiting, "one outstanding click phase");
                awaiting = true;
                Files.writeString(getDataFolder().toPath().resolve("connected-phase.txt"), phase + ":" + button + "\n");
            } catch (Throwable failure) { abort(failure); }
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = false)
        public void click(InventoryClickEvent event) {
            if (finished || event.getWhoClicked() != player) return;
            try {
                check(awaiting && event.getRawSlot() == button
                    && event.getView().getTopInventory().getHolder() == menu,
                    "expected connected button event and menu");
                awaiting = false;
                check(event.isCancelled(), "registered machine button prevented ordinary pickup");
                Bukkit.getScheduler().runTask(NativeMobCardRefreshProbe.this, this::verifyPhase);
            } catch (Throwable failure) { abort(failure); }
        }

        private void verifyPhase() {
            if (finished) return;
            try {
                check(player.isOnline(), "connected player retained");
                check(Arrays.equals(templateBytes, template.serializeAsBytes()), "connected recipe template unchanged");
                if (phase == 0) {
                    verifyInfuserInputs(menu, slots, ingredients, "connected no power");
                    check(detached(menu.getItemInSlot(output)) == null && infuser.getChargeLong(loc) == 0,
                        "connected no-power refusal");
                    menu.replaceExistingItem(output, obstruction.clone());
                    infuser.setCharge(loc, (long) cost);
                } else if (phase == 1) {
                    verifyInfuserInputs(menu, slots, ingredients, "connected blocked output");
                    check(obstruction.equals(menu.getItemInSlot(output)) && infuser.getChargeLong(loc) == cost,
                        "connected blocked output refusal");
                    menu.replaceExistingItem(output, null);
                } else if (phase == 2) {
                    ItemStack made = menu.getItemInSlot(output);
                    check(made != null, "connected crafted output");
                    verifyOutputIdentity(made, "cow", Material.IRON_CHESTPLATE, 2302106, "connected output");
                    check(made.isSimilar(template), "connected recipe exact metadata");
                    verifyInfuserInputs(menu, slots, new ItemStack[slots.length], "connected consumed inputs");
                    check(infuser.getChargeLong(loc) == 0, "connected exact charge debit");
                    successfulOutput = made.serializeAsBytes();
                    infuser.setCharge(loc, (long) cost);
                } else if (phase == 3) {
                    verifyInfuserInputs(menu, slots, new ItemStack[slots.length], "connected repeat inputs");
                    check(Arrays.equals(successfulOutput, menu.getItemInSlot(output).serializeAsBytes())
                        && infuser.getChargeLong(loc) == cost, "connected repeat cannot duplicate or drain energy");
                    finished = true;
                    results.add("PASS actual connected inventory clicks conserve infuser inputs charge and card identity");
                    Files.writeString(getDataFolder().toPath().resolve("connected-complete.txt"), "PASS\n");
                    player.closeInventory();
                    Bukkit.getScheduler().runTaskLater(NativeMobCardRefreshProbe.this,
                        NativeMobCardRefreshProbe.this::finish, 20L);
                    return;
                } else throw new AssertionError("Unexpected connected phase");
                phase++;
                // Give the real client time to observe the updated container state.
                Bukkit.getScheduler().runTaskLater(NativeMobCardRefreshProbe.this, this::signal, 5L);
            } catch (Throwable failure) { abort(failure); }
        }

        private void abort(Throwable failure) {
            if (finished) return;
            finished = true;
            fail("connected infuser", failure);
            finish();
        }
    }

    private static ItemStack detached(ItemStack source) {
        if (source == null || source.getType().isAir() || source.getAmount() == 0) return null;
        ItemStack copy = new ItemStack(source.getType(), source.getAmount());
        if (source.hasItemMeta() && !copy.setItemMeta(source.getItemMeta())) {
            throw new AssertionError("native stack rejected recipe metadata");
        }
        return copy;
    }

    private void verifyInfuserClick(MobDataInfuser infuser, Location loc, BlockMenu menu) {
        check(infuser.getId().equals(StoredBlockLookup.getId(loc)), "native block record identity");
        check(menu == Slimefun.getDatabaseManager().getBlockDataController().getBlockData(loc).getBlockMenu(),
            "authoritative database block menu");
        // Kotlin's machine slot overrides are protected; public getInputSlots
        // on MenuBlock is a different transport-facing overload. Invoke the
        // actual no-argument overrides, never hardcode fixture slot numbers.
        int[] slots = craftingSlots(infuser, "getInputSlots");
        int[] outputs = craftingSlots(infuser, "getOutputSlots");
        check(outputs.length == 1, "registered single output slot");
        int outputSlot = outputs[0];
        int button = infuser.getCraftSlot();
        var handler = menu.getMenuClickHandler(button);
        check(slots.length == 9 && handler != null, "registered nine-slot infuser and actual craft handler");
        Player player = infuserPlayer(loc);
        int cost = infuser.getEnergyConsumptionPerAction();
        check(cost > 0, "positive configured energy cost");
        String[] ids = {"cow", "bee", "zombie", "wither", "pig", "sheep"};
        Material[] materials = {Material.IRON_CHESTPLATE, Material.COPPER_CHESTPLATE,
            Material.DIAMOND_CHESTPLATE, Material.NETHERITE_CHESTPLATE,
            Material.IRON_CHESTPLATE, Material.IRON_CHESTPLATE};
        int[] models = {2302106, 2302100, 2302142, 2302138, 2303000, 2303000};
        for (int n = 0; n < ids.length; n++) {
            String id = ids[n];
            var recipe = infuser.getRecipes().stream()
                .filter(r -> id.equals(MobDataCard.Companion.getMobDataId(r.getOutput())))
                .findFirst().orElseThrow();
            ItemStack[] ingredients = Arrays.stream(recipe.getInput()).map(NativeMobCardRefreshProbe::detached)
                .toArray(ItemStack[]::new);
            check(ingredients.length == slots.length, id + " recipe dimensions");
            for (int i = 0; i < slots.length; i++) menu.replaceExistingItem(slots[i], detached(ingredients[i]));
            menu.replaceExistingItem(outputSlot, null);
            check(recipe.check(Arrays.stream(slots).mapToObj(menu::getItemInSlot).toArray(ItemStack[]::new), true),
                id + " strict recipe matches actual menu");
            byte[] templateBefore = recipe.getOutput().serializeAsBytes();
            infuser.setCharge(loc, 0L);
            check(!handler.onClick(player, button, menu.getItemInSlot(button), new ClickAction(false, false)),
                id + " no-power button intercepted");
            verifyInfuserInputs(menu, slots, ingredients, id + " no power");
            check(detached(menu.getItemInSlot(outputSlot)) == null && infuser.getChargeLong(loc) == 0,
                id + " no output without energy");
            ItemStack obstruction = new ItemStack(Material.DIAMOND, 64);
            menu.replaceExistingItem(outputSlot, obstruction.clone());
            infuser.setCharge(loc, (long) cost);
            check(infuser.getChargeLong(loc) == cost, id + " charged");
            check(!handler.onClick(player, button, menu.getItemInSlot(button), new ClickAction(false, false)),
                id + " blocked button intercepted");
            verifyInfuserInputs(menu, slots, ingredients, id + " blocked output");
            check(obstruction.equals(menu.getItemInSlot(outputSlot)) && infuser.getChargeLong(loc) == cost,
                id + " blocked output and charge untouched");
            menu.replaceExistingItem(outputSlot, null);
            check(!handler.onClick(player, button, menu.getItemInSlot(button), new ClickAction(false, false)),
                id + " successful button intercepted");
            ItemStack output = menu.getItemInSlot(outputSlot);
            check(output != null, id + " physical menu produced output");
            verifyOutputIdentity(output, id, materials[n], models[n], "physical infuser");
            check(output.isSimilar(recipe.getOutput()), id + " physical output equals recipe metadata");
            verifyInfuserInputs(menu, slots, new ItemStack[slots.length], id + " consumed exact input");
            check(infuser.getChargeLong(loc) == 0, id + " exact energy consumed");
            byte[] outputBefore = output.serializeAsBytes();
            infuser.setCharge(loc, (long) cost);
            check(!handler.onClick(player, button, menu.getItemInSlot(button), new ClickAction(false, false)),
                id + " repeated empty-input button intercepted");
            check(Arrays.equals(outputBefore, menu.getItemInSlot(outputSlot).serializeAsBytes())
                && infuser.getChargeLong(loc) == cost, id + " repeat cannot duplicate output or drain energy");
            verifyInfuserInputs(menu, slots, new ItemStack[slots.length], id + " repeat input empty");
            check(Arrays.equals(templateBefore, recipe.getOutput().serializeAsBytes()), id + " registry template unchanged");
        }
    }

    private static int[] craftingSlots(MobDataInfuser infuser, String methodName) {
        try {
            Class<?> type = Class.forName(
                "net.guizhanss.infinityexpansion2.implementation.items.machines.abstracts.AbstractCraftingMachine",
                false, infuser.getClass().getClassLoader());
            Method method = type.getDeclaredMethod(methodName);
            method.setAccessible(true);
            return ((int[]) method.invoke(infuser)).clone();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Cannot inspect registered infuser slot layout: " + methodName, e);
        }
    }

    private void verifyInfuserInputs(BlockMenu menu, int[] slots, ItemStack[] expected, String stage) {
        for (int i = 0; i < slots.length; i++) {
            check(Objects.equals(detached(menu.getItemInSlot(slots[i])), expected[i]), stage + " slot " + slots[i]);
        }
    }

    private Player infuserPlayer(Location loc) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "getName" -> "NativeInfuserProbe";
                case "getUniqueId" -> new UUID(0, 941);
                case "getWorld" -> loc.getWorld();
                case "getLocation" -> loc.clone();
                case "getServer" -> Bukkit.getServer();
                case "hasPermission", "isOp", "isOnline" -> true;
                case "getLocale" -> "en_us";
                case "locale" -> java.util.Locale.US;
                case "equals" -> proxy == args[0];
                case "hashCode" -> System.identityHashCode(proxy);
                case "toString" -> "NativeInfuserProbe(player-interface)";
                default -> {
                    Class<?> type = method.getReturnType();
                    if (type == boolean.class) yield false;
                    if (type == int.class) yield 0;
                    if (type == long.class) yield 0L;
                    if (type == float.class) yield 0f;
                    if (type == double.class) yield 0d;
                    if (type == byte.class) yield (byte) 0;
                    if (type == short.class) yield (short) 0;
                    if (type == char.class) yield (char) 0;
                    yield null;
                }
            });
    }

    private void verifyMappedCard(String id, Material material, int guideModel, int outputModel) throws Exception {
        MobDataCard card = MobDataCard.Companion.getMobDataCard(id);
        check(card != null, id + " registered");
        String variantId = card.getId();
        check(Slimefun.getItemTextureService().getModelData(variantId) == guideModel, id + " configured guide model");
        check(card.getItem().getType() == material, id + " guide carrier");
        check(variantId.equals(Slimefun.getItemDataService().getItemData(card.getItem()).orElse(null)), id + " guide identity");
        check(id.equals(MobDataCard.Companion.getMobDataId(card.getItem())), id + " guide mob PDC");
        if (guideModel != 0) check(firstModel(card.getItem()) == guideModel, id + " guide model");
        byte[] guideBefore = card.getItem().serializeAsBytes();
        ItemStack direct = MobDataCard.Companion.buildOutputItem(id, id, card.getItem());
        verifyOutputIdentity(direct, id, material, outputModel, "direct");
        verifyOutputIdentity(direct.clone(), id, material, outputModel, "direct clone");
        ItemStack output = card.getRecipeOutput();
        verifyOutputIdentity(output, id, material, outputModel, "recipe output");
        verifyOutputIdentity(output.clone(), id, material, outputModel, "recipe output clone");
        verifyOutputIdentity(ItemStack.deserializeBytes(output.serializeAsBytes()), id, material, outputModel, "native roundtrip");
        Class<?> registry = Class.forName("net.guizhanss.infinityexpansion2.core.IERegistry");
        List<?> recipes = (List<?>) registry.getMethod("getMobDataInfuserRecipes").invoke(registry.getField("INSTANCE").get(null));
        int matched = 0;
        for (Object recipe : recipes) {
            ItemStack registered = (ItemStack) recipe.getClass().getMethod("getOutput").invoke(recipe);
            if (!id.equals(MobDataCard.Companion.getMobDataId(registered))) continue;
            verifyOutputIdentity(registered, id, material, outputModel, "registered output");
            verifyOutputIdentity(registered.clone(), id, material, outputModel, "registered output clone");
            check(registered.isSimilar(output), id + " registered output parity");
            matched++;
        }
        check(matched == 1, id + " exactly one registered infuser recipe; actual=" + matched);
        // Reproduce the eager API/core finalization overlap deliberately: the
        // already-published recipe must not be appended again or be replaced.
        List<?> beforeRepeatedLoad = new ArrayList<>(recipes);
        card.load();
        card.load();
        check(recipes.equals(beforeRepeatedLoad), id + " repeated load leaves recipe registry unchanged");
        check(Arrays.equals(guideBefore, card.getItem().serializeAsBytes()), id + " guide unchanged");
    }

    private void verifyOutputIdentity(ItemStack output, String id, Material material, int model, String stage) {
        try {
            verifyOutputIdentity(output, id, material, model);
        } catch (AssertionError failure) {
            throw new AssertionError(stage + ": " + failure.getMessage(), failure);
        }
    }

    private void verifyOutputIdentity(ItemStack output, String id, Material material, int model) {
        check(output.getType() == material, id + " output carrier");
        check(output.getAmount() == 1, id + " output quantity");
        check("IE_MOB_DATA_CARD".equals(Slimefun.getItemDataService().getItemData(output).orElse(null)),
                id + " generic output ID; actual=" + Slimefun.getItemDataService().getItemData(output).orElse(null)
                        + "; class=" + output.getClass().getName());
        check(id.equals(MobDataCard.Companion.getMobDataId(output)), id + " variant output PDC");
        check(SlimefunItem.getByItem(output) instanceof MobDataCard, id + " recognized card");
        check(firstModel(output) == model, id + " output model");
    }

    private int firstModel(ItemStack item) {
        List<Float> floats = item.getItemMeta().getCustomModelDataComponent().getFloats();
        check(!floats.isEmpty(), "configured model is present");
        return floats.get(0).intValue();
    }

    private void category(String id, Material expected) {
        MobDataCard card = MobDataCard.Companion.getMobDataCard(id);
        check(card != null, id + " registered");
        check(card.getItem().getType() == expected, id + " guide texture");
        check(card.getRecipeOutput().getType() == expected, id + " output texture");
    }
    private ItemStack template(String id) { return new ItemStack(Objects.requireNonNull(MobDataCard.Companion.getMobDataCard(id)).getItem()); }
    private ItemStack stale(String id, Material material, boolean generic) {
        ItemStack item = template(id).withType(material);
        ItemMeta meta = item.getItemMeta();
        // This is a synthetic historical card from before the numeric pack.
        // Fresh v84 servers seed models on registered templates; cloning the
        // current template must not accidentally turn this old-card control
        // into a protected custom-artwork control.
        meta.setCustomModelDataComponent(null);
        if (generic) meta.getPersistentDataContainer().set(SF, PersistentDataType.STRING, "IE_MOB_DATA_CARD");
        meta.getPersistentDataContainer().set(OWNER, PersistentDataType.LONG, 9000000001L);
        meta.getPersistentDataContainer().set(BYTES, PersistentDataType.BYTE_ARRAY, new byte[]{-1, 0, 42, 127});
        check(item.setItemMeta(meta), "Historical fixture metadata accepted");
        check(item.getItemMeta().getCustomModelDataComponent().getFloats().isEmpty(),
            "Historical fixture must not inherit the current registered model");
        return item;
    }
    private static void set(ItemStack item, NamespacedKey key, String value) { ItemMeta meta=item.getItemMeta();meta.getPersistentDataContainer().set(key,PersistentDataType.STRING,value);item.setItemMeta(meta); }
    private ItemStack refresh(ItemStack item) throws Exception { return (ItemStack) refresh.invoke(MobDataCard.Companion, item); }
    private void preserved(ItemStack source, ItemStack updated, Material material) {
        check(updated != null, "replacement produced");
        check(updated.getType() == material, "target material");
        check(updated.getAmount() == source.getAmount(), "stack amount retained");
        check(updated.getItemMeta().getPersistentDataContainer().equals(source.getItemMeta().getPersistentDataContainer()), "all typed persistent metadata retained");
    }
    private void check(boolean condition, String detail) { assertions++;if (!condition) throw new AssertionError(detail); }
    private void run(String name, Checked action) { try { action.run();results.add("PASS " + name);getLogger().info("CARD_PROBE_PASS " + name); } catch (Throwable failure) { fail(name, failure); } }
    private void fail(String name, Throwable failure) { failures++;results.add("FAIL " + name + ": " + failure);getLogger().log(Level.SEVERE,"CARD_PROBE_FAIL " + name,failure); }
    private void finish() {
        results.add("Assertions: " + assertions + "; failures: " + failures);
        results.add("Paper: " + Bukkit.getVersion());
        try { getDataFolder().mkdirs();Files.write(getDataFolder().toPath().resolve("results.txt"), results); } catch (Exception failure) { getLogger().log(Level.SEVERE,"Could not retain probe results",failure); }
        getLogger().info("CARD_PROBE_RESULT assertions=" + assertions + " failures=" + failures);
        Bukkit.shutdown();
    }
    @FunctionalInterface private interface Checked { void run() throws Exception; }
}
