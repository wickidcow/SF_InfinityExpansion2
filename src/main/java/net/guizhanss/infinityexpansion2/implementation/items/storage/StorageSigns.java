package net.guizhanss.infinityexpansion2.implementation.items.storage;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockSupport;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.HangingSign;
import org.bukkit.block.data.type.WallHangingSign;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** Native attached signs. Display text is never a source of inventory data. */
final class StorageSigns {
    private static final BlockFace[] FACES = {BlockFace.UP, BlockFace.NORTH, BlockFace.EAST,
        BlockFace.SOUTH, BlockFace.WEST, BlockFace.DOWN};
    private static final NamespacedKey LAST_TEXT =
        java.util.Objects.requireNonNull(NamespacedKey.fromString("infinityexpansion2:storage_sign_front"));
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private StorageSigns() {}

    private static Block loadedRelative(Block origin, BlockFace face) {
        World world = origin.getWorld();
        int x = origin.getX() + face.getModX(), y = origin.getY() + face.getModY();
        int z = origin.getZ() + face.getModZ();
        if (y < world.getMinHeight() || y >= world.getMaxHeight()
                || !Bukkit.isOwnedByCurrentRegion(world, x >> 4, z >> 4)
                || !world.isChunkLoaded(x >> 4, z >> 4)) return null;
        return world.getBlockAt(x, y, z);
    }

    static boolean supportedBy(BlockFace fromUnit, BlockData data) {
        if (fromUnit == BlockFace.UP) return data instanceof org.bukkit.block.data.type.Sign;
        if (fromUnit == BlockFace.DOWN) return data instanceof HangingSign;
        if (data instanceof WallSign wall) return wall.getFacing() == fromUnit;
        // A wall hanging sign is supported along its crossbar, not behind its text.
        return data instanceof WallHangingSign hanging && perpendicular(fromUnit, hanging.getFacing());
    }

    private static boolean perpendicular(BlockFace a, BlockFace b) {
        return a.getModX() * b.getModX() + a.getModZ() * b.getModZ() == 0;
    }

    private static boolean attached(Block neighbor, BlockFace face) {
        if (neighbor == null || !neighbor.getType().name().endsWith("_SIGN")) return false;
        BlockData data = neighbor.getBlockData();
        if (!supportedBy(face, data)) return false;
        if (!(data instanceof WallHangingSign)) return true;
        // Never claim or mine a hanging sign which also has another support.
        Block other = loadedRelative(neighbor, face);
        if (other == null) return false;
        BlockData support = other.getBlockData();
        return !(support instanceof WallHangingSign crossbar && perpendicular(face, crossbar.getFacing()))
            && !support.isFaceSturdy(face.getOppositeFace(), BlockSupport.FULL);
    }

    /** Run inside the storage break guard, after its drops have been verified.
     * The player's independent sign break runs protection, tool and vanilla loot rules.
     * Never synthesize a second item or refund a sign that another plugin handled. */
    static void detach(Block unit, Player player) {
        for (BlockFace face : FACES) {
            Block sign = loadedRelative(unit, face);
            if (!attached(sign, face)) continue;
            if (sign.getState() instanceof Sign state && foreignData(state)) throw new SignHeld();
            if (!player.breakBlock(sign) || attached(sign, face)) throw new SignHeld();
        }
    }

    static final class SignHeld extends RuntimeException {
        SignHeld() { super("Remove the attached sign first"); }
    }

    private static boolean foreignData(Sign sign) {
        Set<NamespacedKey> keys = sign.getPersistentDataContainer().getKeys();
        return !keys.isEmpty() && (keys.size() != 1 || !keys.contains(LAST_TEXT));
    }

    static void refresh(Block unit, StorageCache cache, ItemStack output, Logger logger) {
        try {
            String[] normal = null, shortLines = null;
            for (BlockFace face : FACES) {
                Block candidate = loadedRelative(unit, face);
                if (!attached(candidate, face) || !(candidate.getState() instanceof Sign sign)
                        || sign.isWaxed() || sign.getAllowedEditorUniqueId() != null || foreignData(sign)) continue;
                var front = sign.getSide(Side.FRONT);
                var pdc = sign.getPersistentDataContainer();
                String previous = pdc.get(LAST_TEXT, PersistentDataType.STRING);
                if (!writable(front.lines(), previous)) continue;
                boolean narrow = sign instanceof org.bukkit.block.HangingSign;
                if (narrow && shortLines == null) shortLines = lines(cache, output, true);
                if (!narrow && normal == null) normal = lines(cache, output, false);
                String[] next = narrow ? shortLines : normal;
                String marker = String.join("\n", next);
                if (marker.equals(previous) && matches(front.lines(), next)) continue;
                for (int i = 0; i < 4; i++) front.line(i, Component.text(next[i]));
                pdc.set(LAST_TEXT, PersistentDataType.STRING, marker);
                sign.update(false, false);
            }
        } catch (RuntimeException ex) {
            // A cosmetic failure must never abort transfers or quarantine storage.
            logger.log(Level.FINE, "Storage sign refresh skipped at " + unit.getLocation(), ex);
        }
    }

    private static boolean matches(List<Component> actual, String[] expected) {
        if (expected.length != 4 || actual.size() != 4) return false;
        for (int i = 0; i < 4; i++) {
            if (!Component.text(expected[i]).equals(actual.get(i))) return false;
        }
        return true;
    }

    static boolean writable(List<Component> front, String previous) {
        // Stop as soon as a player edits any line, including styled or interactive text.
        return matches(front, new String[]{"", "", "", ""})
            || matches(front, new String[]{"[IE2]", "", "", ""})
            || previous != null && matches(front, previous.split("\n", -1));
    }

    static String[] lines(StorageCache cache, ItemStack output, boolean narrow) {
        StorageReadout view = StorageReadout.read(cache, output);
        if (view == null) return new String[]{"Check", "storage", "", ""};
        ItemStack identity = view.reserve() > 0 ? cache.getItemStack() : output;
        String name = view.total() == 0 ? "Empty" : itemName(identity);
        String[] label = wrap(name, narrow ? 9 : 14);
        String status = view.separateOutput() == 0 ? "Total" : "Other +" + view.separateOutput();
        // A hanging sign fits ten digits. Keep all digits of a tier 10 total
        // by wrapping at a thousands separator and using one line for the name.
        if (narrow && view.total() >= 10_000_000_000L) {
            String total = StorageReadout.number(view.total());
            int split = total.length() - 7;
            return new String[]{label[0], status, total.substring(0, split), total.substring(split)};
        }
        return new String[]{label[0], label[1], status,
            narrow ? Long.toString(view.total()) : StorageReadout.number(view.total())};
    }

    private static String itemName(ItemStack item) {
        if (item.hasItemMeta()) {
            var meta = item.getItemMeta();
            Component name = meta.hasCustomName() ? meta.customName() : meta.hasItemName() ? meta.itemName() : null;
            if (name != null) {
                // Never copy item click, hover or command events onto a sign.
                String plain = PLAIN.serialize(name).replaceAll("(?i)§[0-9a-fk-orx]|[\\p{Cc}\\p{Cf}]", "").strip();
                if (!plain.isEmpty()) return plain;
            }
        }
        StringBuilder text = new StringBuilder();
        for (String word : item.getType().name().toLowerCase(Locale.ROOT).split("_")) {
            if (!text.isEmpty()) text.append(' ');
            text.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return text.toString();
    }

    static String[] wrap(String name, int width) {
        if (name.codePointCount(0, name.length()) <= width) return new String[]{name, ""};
        int end = name.offsetByCodePoints(0, width);
        int split = name.lastIndexOf(' ', end);
        if (split < 1) split = end;
        String rest = name.substring(split).strip();
        if (rest.codePointCount(0, rest.length()) > width) {
            rest = rest.substring(0, rest.offsetByCodePoints(0, width - 1)) + "…";
        }
        return new String[]{name.substring(0, split), rest};
    }
}
