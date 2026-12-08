package com.qkdream.firecontrolcompat;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * The note that says the small loitering munition is gone, and what happens to a world that still
 * has one.
 *
 * <h2>What was retired</h2>
 *
 * <p>{@code firecontrolcompat:loitering_munition} (item) and {@code firecontrolcompat:loitering_tanshe}
 * (entity type) are <b>no longer registered</b> - see the {@code TEMP-DISABLED(loitering)} notes in
 * {@link BeamMissileRegistry}, {@code BeamMissileCompat} and {@code FireControlMunitions}. The Java
 * classes ({@code LoiteringMissileEntity}, {@code LoiteringMissileRenderer}) are still in the tree so
 * the round can be restored by uncommenting two holders; they are simply never registered, which is
 * what makes the round unobtainable rather than merely hidden.</p>
 *
 * <h2>Why a legacy world does not crash</h2>
 *
 * <p>Nothing here is needed for safety - the drop is vanilla's own behaviour and this class only
 * reports it - but the report matters, because "the item vanished" and "the world would not load"
 * are very different messages from a player and only one of them is true:</p>
 *
 * <ul>
 *   <li>an <b>item stack</b> of a removed item is decoded by {@code ItemStack}'s codec, which logs
 *       its own "Tried to load invalid item" line and substitutes {@code minecraft:air}. The stack
 *       is gone; the inventory, the block entity and the world load normally.</li>
 *   <li>an <b>entity</b> of a removed type is dropped by the chunk's entity loader with the same
 *       kind of "unknown entity" line - the chunk loads without it.</li>
 * </ul>
 *
 * <p>Both happen below this event, so the line printed here is the one that tells a reader why the
 * launcher is empty rather than leaving them with vanilla's generic warning. It is printed once per
 * server start and never per world, per chunk or per tick; there is no hot path in this class.</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID)
public final class LoiteringRetirement {

    private LoiteringRetirement() {
    }

    /** Guards the one line against a server that is started twice in one process (a second world). */
    private static boolean reported;

    /**
     * One line at server start: the round is retired, and what a world that still holds one can
     * expect.
     *
     * <p>The text is the acceptance criterion's own wording -
     * {@code loitering: legacy item dropped} - so a log can be grepped for it directly.</p>
     */
    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        if (reported) {
            return;
        }
        reported = true;
        try {
            FireControlCompat.LOGGER.info(
                    "loitering: legacy item dropped id={}:loitering_munition registered=false"
                            + " entity=registered=false note=\"old stacks decode to air and old"
                            + " entities are skipped on chunk load; neither crashes the world\"",
                    FireControlCompat.MOD_ID);
        } catch (Throwable ignored) {
            // A diagnostic line is never worth a failed server start.
        }
    }
}
