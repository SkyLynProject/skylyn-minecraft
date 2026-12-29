package skylyn.minecraft.host;

import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import skylyn.minecraft.core.FarmTickBudget;

/** Opt-in native chunk ticking for already loaded, authorized registered wheat plots.
 * This is a host service, not a player, sensor, farming action or accelerated growth mechanism. */
final class FarmSimulation {
    static final String PROPERTY = "skylyn.simulation.farmTicks";
    private static final UUID OWNER = UUID.fromString("a59fc673-a0cf-4ce8-a0cf-284f9e8c0029");
    private static final TicketController CONTROLLER = new TicketController(
        ResourceLocation.fromNamespaceAndPath("skylyn_minecraft", "farm_simulation"),
        (level, helper) -> {
            // Runtime leases never survive a restart (including a crash). Only our controller's tickets.
            for (UUID owner : List.copyOf(helper.getEntityTickets().keySet())) helper.removeAllTickets(owner);
            for (var owner : List.copyOf(helper.getBlockTickets().keySet())) helper.removeAllTickets(owner);
        });
    record Site(ServerLevel level, ChunkPos chunk) {}
    private final Set<Site> held = new LinkedHashSet<>();
    private final Set<Site> uncertain = new HashSet<>();
    // Separate manager instances are used only for the fixture, with separate owners.
    private final UUID owner;
    FarmSimulation() { this(OWNER); }
    FarmSimulation(UUID owner) { this.owner = owner; }
    static void register(RegisterTicketControllersEvent event) { event.register(CONTROLLER); }
    static boolean enabled() { return Boolean.getBoolean(PROPERTY); }

    void reconcile(Collection<Site> eligible) {
        var desired = FarmTickBudget.select(held, eligible);
        for (Site site : List.copyOf(held)) if (!desired.contains(site) || uncertain.contains(site)) change(site, false);
        for (Site site : desired) if (!held.contains(site) && held.size() < FarmTickBudget.MAX_CHUNKS) change(site, true);
    }
    private void change(Site site, boolean add) {
        try {
            // Keep ownership recorded even if native add throws after modifying the saved ticket set.
            if (add) held.add(site);
            boolean changed = CONTROLLER.forceChunk(site.level(), owner, site.chunk().x, site.chunk().z, add, true);
            if (add && !changed) {
                // Owner is private to this manager; false means an identical ticket already exists.
                SkyLynMod.LOG.warn("SKYLYN_FARM_TICK_TICKET duplicate owner={} dimension={} chunk={}", owner, site.level().dimension().location(), site.chunk());
            }
            if (!add) { held.remove(site); uncertain.remove(site); } // false on removal means absent.
            SkyLynMod.LOG.info("SKYLYN_FARM_TICK_TICKET action={} owner={} dimension={} chunk={} changed={} held={}",
                add ? "ADD" : "REMOVE", owner, site.level().dimension().location(), site.chunk(), changed, held.size());
        } catch (RuntimeException ex) {
            SkyLynMod.LOG.warn("SKYLYN_FARM_TICK_TICKET_ERROR action={} owner={} chunk={}", add ? "ADD" : "REMOVE", owner, site.chunk(), ex);
            // Roll back possible partial addition. Keep the key if cleanup itself fails, so it can be retried.
            uncertain.add(site);
            if (add) change(site, false);
        }
    }
    void close() { reconcile(List.of()); }
}
