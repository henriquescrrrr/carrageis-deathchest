package pt.henrique.deathchest.util;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.BundleContents;
import io.papermc.paper.datacomponent.item.ChargedProjectiles;
import io.papermc.paper.datacomponent.item.ItemContainerContents;
import io.papermc.paper.datacomponent.item.SulfurCubeContent;
import org.bukkit.block.ShulkerBox;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Reads and rewrites the stacks carried inside another stack.
 * <p>
 * As of 26.2 an {@link ItemStack} can hold other stacks in four ways, none of
 * which share an API:
 * <ol>
 *   <li>Shulker boxes and other block-entity items: {@link BlockStateMeta} over a
 *       container block state, or the {@code minecraft:container} component.</li>
 *   <li>Bundles: {@link BundleMeta#getItems()} / {@code minecraft:bundle_contents}.</li>
 *   <li>{@code SULFUR_CUBE_BUCKET}: {@code minecraft:sulfur_cube_content}, read through
 *       {@link SulfurCubeContent#absorbedItem()}. Neither a {@link BlockStateMeta} nor a
 *       {@link BundleMeta}.</li>
 *   <li>Crossbows: {@code minecraft:charged_projectiles}.</li>
 * </ol>
 * The server's {@code ItemStack.validateComponents} recurses into {@code CONTAINER},
 * {@code BUNDLE_CONTENTS} and {@code CHARGED_PROJECTILES} but not
 * {@code SULFUR_CUBE_CONTENT}, so a bucket payload is never sanitised for us.
 * <p>
 * A death chest stores and returns items unchanged, so a loaded container is never
 * refused here. The one rule that has to hold at every depth is the dream-item
 * filter, which {@link #stripMatching(ItemStack, Predicate)} applies.
 */
public final class ContainerItemUtil {

    /**
     * Levels of nesting inspected. Vanilla caps the reachable depth well below this;
     * the bound exists so a datapack-deepened or malformed cyclic payload cannot loop.
     */
    public static final int MAX_NESTING_DEPTH = 3;

    private ContainerItemUtil() {}

    /**
     * Stacks held directly inside this one, across all four nesting classes.
     * Empty when the stack holds nothing or is not a container.
     */
    public static List<ItemStack> payloadOf(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return List.of();

        List<ItemStack> out = new ArrayList<>();

        // getItemMeta() clones, so the meta routes are gated on the type name first.
        // The component reads below are map lookups and cover what the gate misses,
        // including block-entity items that are not shulker boxes.
        String typeName = stack.getType().name();
        if (typeName.endsWith("SHULKER_BOX")) {
            if (stack.getItemMeta() instanceof BlockStateMeta bsm
                    && bsm.getBlockState() instanceof ShulkerBox box) {
                addNonEmpty(out, box.getInventory().getContents());
            }
        } else if (typeName.endsWith("BUNDLE")) {
            if (stack.getItemMeta() instanceof BundleMeta bundle) {
                addNonEmpty(out, bundle.getItems());
            }
        }

        if (out.isEmpty() && stack.hasData(DataComponentTypes.CONTAINER)) {
            ItemContainerContents container = stack.getData(DataComponentTypes.CONTAINER);
            if (container != null) addNonEmpty(out, container.contents());
        }
        if (out.isEmpty() && stack.hasData(DataComponentTypes.BUNDLE_CONTENTS)) {
            BundleContents bundle = stack.getData(DataComponentTypes.BUNDLE_CONTENTS);
            if (bundle != null) addNonEmpty(out, bundle.contents());
        }
        if (stack.hasData(DataComponentTypes.SULFUR_CUBE_CONTENT)) {
            SulfurCubeContent cube = stack.getData(DataComponentTypes.SULFUR_CUBE_CONTENT);
            if (cube != null) addNonEmpty(out, List.of(cube.absorbedItem()));
        }
        if (stack.hasData(DataComponentTypes.CHARGED_PROJECTILES)) {
            ChargedProjectiles charged = stack.getData(DataComponentTypes.CHARGED_PROJECTILES);
            if (charged != null) addNonEmpty(out, charged.projectiles());
        }

        return out;
    }

    /**
     * Removes every nested stack that {@code match} accepts, at any depth up to
     * {@link #MAX_NESTING_DEPTH}, leaving the container and the rest of its payload
     * in place. Mutates {@code stack}; callers must pass a stack they own.
     *
     * @return true if anything was removed
     */
    public static boolean stripMatching(ItemStack stack, Predicate<ItemStack> match) {
        return stripMatching(stack, match, 0);
    }

    private static boolean stripMatching(ItemStack stack, Predicate<ItemStack> match, int depth) {
        if (stack == null || stack.getType().isAir() || depth >= MAX_NESTING_DEPTH) {
            return false;
        }
        boolean changed = stripBlockState(stack, match, depth);
        changed |= stripBundle(stack, match, depth);
        changed |= stripSulfurCube(stack, match, depth);
        changed |= stripChargedProjectiles(stack, match, depth);
        return changed;
    }

    private static boolean stripBlockState(ItemStack stack, Predicate<ItemStack> match, int depth) {
        if (!(stack.getItemMeta() instanceof BlockStateMeta bsm) || !bsm.hasBlockState()) return false;
        if (!(bsm.getBlockState() instanceof ShulkerBox box)) return false;

        ItemStack[] contents = box.getInventory().getContents();
        boolean changed = false;
        for (int i = 0; i < contents.length; i++) {
            ItemStack nested = contents[i];
            if (nested == null || nested.getType().isAir()) continue;
            if (match.test(nested)) {
                contents[i] = null;
                changed = true;
            } else if (stripMatching(nested, match, depth + 1)) {
                changed = true;
            }
        }
        if (changed) {
            box.getInventory().setContents(contents);
            bsm.setBlockState(box);
            stack.setItemMeta(bsm);
        }
        return changed;
    }

    private static boolean stripBundle(ItemStack stack, Predicate<ItemStack> match, int depth) {
        if (!(stack.getItemMeta() instanceof BundleMeta bundle) || !bundle.hasItems()) return false;

        List<ItemStack> kept = new ArrayList<>();
        boolean changed = false;
        for (ItemStack nested : bundle.getItems()) {
            if (nested == null || nested.getType().isAir()) continue;
            if (match.test(nested)) {
                changed = true;
                continue;
            }
            if (stripMatching(nested, match, depth + 1)) {
                changed = true;
            }
            kept.add(nested);
        }
        if (changed) {
            bundle.setItems(kept);
            stack.setItemMeta(bundle);
        }
        return changed;
    }

    private static boolean stripSulfurCube(ItemStack stack, Predicate<ItemStack> match, int depth) {
        if (!stack.hasData(DataComponentTypes.SULFUR_CUBE_CONTENT)) return false;
        SulfurCubeContent cube = stack.getData(DataComponentTypes.SULFUR_CUBE_CONTENT);
        if (cube == null) return false;

        ItemStack absorbed = cube.absorbedItem();
        if (absorbed == null || absorbed.getType().isAir()) return false;

        if (match.test(absorbed)) {
            stack.resetData(DataComponentTypes.SULFUR_CUBE_CONTENT);
            return true;
        }
        if (stripMatching(absorbed, match, depth + 1)) {
            stack.setData(DataComponentTypes.SULFUR_CUBE_CONTENT,
                    SulfurCubeContent.sulfurCubeContent(absorbed));
            return true;
        }
        return false;
    }

    private static boolean stripChargedProjectiles(ItemStack stack, Predicate<ItemStack> match, int depth) {
        if (!stack.hasData(DataComponentTypes.CHARGED_PROJECTILES)) return false;
        ChargedProjectiles charged = stack.getData(DataComponentTypes.CHARGED_PROJECTILES);
        if (charged == null) return false;

        List<ItemStack> kept = new ArrayList<>();
        boolean changed = false;
        for (ItemStack nested : charged.projectiles()) {
            if (nested == null || nested.getType().isAir()) continue;
            if (match.test(nested)) {
                changed = true;
                continue;
            }
            if (stripMatching(nested, match, depth + 1)) {
                changed = true;
            }
            kept.add(nested);
        }
        if (changed) {
            if (kept.isEmpty()) {
                stack.resetData(DataComponentTypes.CHARGED_PROJECTILES);
            } else {
                stack.setData(DataComponentTypes.CHARGED_PROJECTILES,
                        ChargedProjectiles.chargedProjectiles(kept));
            }
        }
        return changed;
    }

    private static void addNonEmpty(List<ItemStack> out, ItemStack[] items) {
        if (items == null) return;
        for (ItemStack i : items) {
            if (i != null && !i.getType().isAir()) out.add(i);
        }
    }

    private static void addNonEmpty(List<ItemStack> out, List<ItemStack> items) {
        if (items == null) return;
        for (ItemStack i : items) {
            if (i != null && !i.getType().isAir()) out.add(i);
        }
    }
}
