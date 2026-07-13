package me.lite.tpaplugin;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Handles /sethome, /home, and /back data.
 *
 * Version compatibility: 1.13+
 *  • Materials added after 1.13 (SOUL_FIRE, POWDER_SNOW, etc.) are looked up
 *    safely at class-load time — if they don't exist they're simply not added
 *    to the set, so the plugin never crashes on older servers.
 *  • world.getMinHeight() (added 1.17) is wrapped in a helper that returns 0
 *    on 1.13–1.16 where the world always started at Y=0.
 */
public class HomeManager {

    // ── Version-safe material sets (built once at class load) ─────────
    //
    // Using a switch/case on Material enum constants that don't exist in
    // the running server version causes a NoSuchFieldError at class-load
    // time and crashes the plugin. Instead we build Sets here: if a
    // Material.valueOf() call fails we simply skip it.

    private static final Set<Material> HAZARDOUS = EnumSet.noneOf(Material.class);
    private static final Set<Material> WATER_LIKE = EnumSet.noneOf(Material.class);

    static {
        // Available in all 1.13+ versions
        addSafe(HAZARDOUS, "LAVA");
        addSafe(HAZARDOUS, "FIRE");
        addSafe(HAZARDOUS, "MAGMA_BLOCK");
        addSafe(HAZARDOUS, "CACTUS");
        // Added in 1.14
        addSafe(HAZARDOUS, "SWEET_BERRY_BUSH");
        addSafe(HAZARDOUS, "WITHER_ROSE");
        // Added in 1.16
        addSafe(HAZARDOUS, "SOUL_FIRE");
        // Added in 1.17
        addSafe(HAZARDOUS, "POWDER_SNOW");

        // Water / drowning blocks
        addSafe(WATER_LIKE, "WATER");
        addSafe(WATER_LIKE, "KELP");
        addSafe(WATER_LIKE, "KELP_PLANT");
        addSafe(WATER_LIKE, "SEAGRASS");
        addSafe(WATER_LIKE, "TALL_SEAGRASS");
    }

    /** Adds a Material by name; silently skips if it doesn't exist in this version. */
    private static void addSafe(Set<Material> set, String name) {
        try {
            set.add(Material.valueOf(name));
        } catch (IllegalArgumentException ignored) {
            // Material doesn't exist in this MC version — skip it
        }
    }

    // All tunable values are read from config.yml at call-time so that
    // /tpaplugin reload picks them up without restarting the server.

    private final tpaplugin plugin;

    private File              homesFile;
    private FileConfiguration homesConfig;

    private File              backFile;
    private FileConfiguration backConfig;

    public HomeManager(tpaplugin plugin) {
        this.plugin = plugin;
        loadFiles();
    }

    // ─────────────────────────── /sethome ────────────────────────────

    public void setHome(Player player, Location loc) {
        String path = player.getUniqueId().toString();
        saveLocationToConfig(homesConfig, path, loc);
        saveHomesFile();
        player.sendMessage("§aHome set successfully!");
    }

    // ─────────────────────────── /home ───────────────────────────────

    public void goHome(Player player) {
        String path = player.getUniqueId().toString();
        Location home = loadLocationFromConfig(homesConfig, path);

        if (home == null) {
            player.sendMessage("§cYou haven't set a home yet. Use §e/sethome §cfirst.");
            return;
        }

        player.teleport(home);
        player.sendMessage("§aTeleported to your home!");
    }

    // ─────────────────────────── /back ───────────────────────────────

    /** Called by PlayerDeathListener on every death. */
    public void saveDeathLocation(Player player, Location loc) {
        saveLocationToConfig(backConfig, player.getUniqueId().toString(), loc);
        saveBackFile();
    }

    public void goBack(Player player) {
        Location death = loadLocationFromConfig(backConfig, player.getUniqueId().toString());

        // ── 1. No saved death location ────────────────────────────────
        if (death == null) {
            player.sendMessage("§cNo death location is saved yet.");
            return;
        }

        // ── 2. Death location is safe → teleport directly ─────────────
        if (isSafe(death, fetchMonsters(death))) {
            player.teleport(death);
            player.sendMessage("§aTeleported back to your last death location.");
            return;
        }

        // ── 3. Death location is dangerous → find nearest safe spot ───
        player.sendMessage("§eYour death location is not safe. Searching for the nearest safe position nearby...");
        Location safe = findNearestSafe(death);

        if (safe != null) {
            player.teleport(safe);
            player.sendMessage("§aTeleported to the nearest safe position near your death location.");
        } else {
            player.sendMessage("§cCould not find any safe position near your death location right now.");
        }
    }

    // ─────────────────────────── Safety checking ─────────────────────

    // ── Config shortcuts ──────────────────────────────────────────────

    private int cfg(String path, int def)  { return plugin.getConfig().getInt(path, def); }

    private int monsterRadius()    { return cfg("monsters.radius",       5);   }
    private int monsterThreshold() { return cfg("monsters.threshold",    3);   }
    private int searchRadius()     { return cfg("back.search-radius",    15);  }
    private int netherRoofY()      { return cfg("back.nether-roof-y",    120); }
    private int netherFloorY()     { return cfg("back.nether-floor-y",   5);   }
    private int netherYScan()      { return cfg("back.nether-y-scan",    20);  }

    // ── Monster fetch ─────────────────────────────────────────────────

    /**
     * Fetches all Monster entities within (searchRadius + monsterRadius) of
     * the origin once, so the search loop can reuse the list cheaply.
     */
    private List<Entity> fetchMonsters(Location origin) {
        double r = searchRadius() + monsterRadius();
        return origin.getWorld().getNearbyEntities(origin, r, r, r)
                .stream()
                .filter(e -> e instanceof Monster)
                .collect(Collectors.toList());
    }

    /**
     * Returns true only when ALL of the following hold for {@code loc}
     * (where loc.Y is the player's feet position):
     *
     *  • Ground (Y-1)  : solid block that is NOT an instant-damage hazard
     *  • Feet  (Y)     : non-solid, non-hazardous, NOT water
     *  • Head  (Y+1)   : non-solid, non-hazardous, NOT water
     *  • Monsters      : fewer than MONSTER_THRESHOLD within MONSTER_RADIUS blocks
     */
    private boolean isSafe(Location loc, List<Entity> monsters) {
        World world = loc.getWorld();
        int x = loc.getBlockX();
        int y = loc.getBlockY();
        int z = loc.getBlockZ();

        // Hard-reject the Nether roof — never teleport above netherRoofY() in the Nether
        if (world.getEnvironment() == World.Environment.NETHER
                && (y >= netherRoofY() || y < netherFloorY())) return false;

        // Bounds: need y-1 (ground), y (feet), y+1 (head)
        if (y - 1 < worldMinHeight(world) || y + 1 >= world.getMaxHeight()) return false;

        Block ground = world.getBlockAt(x, y - 1, z);
        Block feet   = world.getBlockAt(x, y,     z);
        Block head   = world.getBlockAt(x, y + 1, z);

        // Ground must be solid and not a hazard (covers fall + lava-floor)
        if (!ground.getType().isSolid())          return false; // fall / void / air gap
        if (isHazardous(ground.getType()))         return false; // magma, lava surface, etc.

        // Feet: must be passable, not hazardous, not water
        if (feet.getType().isSolid())              return false; // suffocation
        if (isHazardous(feet.getType()))           return false; // lava / fire
        if (isWater(feet.getType()))               return false; // drowning

        // Head: same rules
        if (head.getType().isSolid())              return false; // suffocation
        if (isHazardous(head.getType()))           return false; // lava / fire
        if (isWater(head.getType()))               return false; // drowning

        // Monster density check (uses pre-fetched list for speed)
        int mr = monsterRadius();
        long nearbyMonsters = monsters.stream()
                .filter(e -> e.getLocation().distanceSquared(loc) <= (double) mr * mr)
                .count();
        if (nearbyMonsters >= monsterThreshold())  return false; // too many mobs

        return true;
    }

    // ─────────────────────────── Nearest-safe search ─────────────────

    /**
     * Searches outward from {@code origin} in expanding rings.
     *
     * Nether  – getHighestBlockYAt() returns the bedrock ROOF (Y≈127), which would
     *           send the player above the ceiling. So in the Nether we skip the
     *           surface scan completely and only scan Y levels that are safely
     *           inside the Nether (NETHER_FLOOR_Y … NETHER_ROOF_Y).
     *
     * Overworld / End – scan the world surface AND ±5 Y around the death location
     *                   (handles underground deaths).
     */
    private Location findNearestSafe(Location origin) {
        World   world  = origin.getWorld();
        boolean nether = world.getEnvironment() == World.Environment.NETHER;

        int   ox  = origin.getBlockX();
        int   oy  = origin.getBlockY();
        int   oz  = origin.getBlockZ();
        float yaw   = origin.getYaw();
        float pitch = origin.getPitch();

        // Y bounds that keep us inside this dimension (all read from config)
        int minY       = nether ? netherFloorY()  : worldMinHeight(world) + 1;
        int maxY       = nether ? netherRoofY()   : world.getMaxHeight() - 2;
        int yScanRange = nether ? netherYScan()   : 5;

        List<Entity> monsters = fetchMonsters(origin); // fetched once, reused for every candidate

        for (int radius = 1; radius <= searchRadius(); radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    // Walk only the outermost ring of each radius
                    if (Math.abs(dx) != radius && Math.abs(dz) != radius) continue;

                    int x = ox + dx;
                    int z = oz + dz;

                    // ── a) World surface scan (Overworld / End ONLY) ──────
                    // Skipped in the Nether because getHighestBlockYAt returns
                    // the bedrock roof, not the interior Nether floor.
                    if (!nether) {
                        int surfY = world.getHighestBlockYAt(x, z) + 1;
                        if (surfY >= minY && surfY <= maxY) {
                            Location surf = new Location(world, x + 0.5, surfY, z + 0.5, yaw, pitch);
                            if (isSafe(surf, monsters)) return surf;
                        }
                    }

                    // ── b) Vertical scan around the death Y ──────────────
                    // This is the ONLY scan in the Nether, and a fallback for
                    // underground deaths in other dimensions.
                    for (int dy = -yScanRange; dy <= yScanRange; dy++) {
                        int y = oy + dy;
                        if (y < minY || y > maxY) continue; // never leave valid dimension space
                        Location candidate = new Location(world, x + 0.5, y, z + 0.5, yaw, pitch);
                        if (isSafe(candidate, monsters)) return candidate;
                    }
                }
            }
        }
        return null;
    }

    // ─────────────────────────── Block helpers ────────────────────────

    private boolean isHazardous(Material mat) { return HAZARDOUS.contains(mat);  }
    private boolean isWater(Material mat)     { return WATER_LIKE.contains(mat); }

    /**
     * world.getMinHeight() was added in 1.17 and doesn't exist in the 1.13 API
     * we compile against — so a direct call causes a compile error, not just a
     * runtime error. Reflection lets us call it by name at runtime: on 1.17+ it
     * returns the real min height (e.g. -64 for deep-cave worlds); on 1.13–1.16
     * the method doesn't exist so we catch the exception and return 0, which was
     * always the correct minimum before 1.17.
     */
    private static int worldMinHeight(World world) {
        try {
            return (int) world.getClass().getMethod("getMinHeight").invoke(world);
        } catch (Exception e) {
            return 0; // 1.13–1.16: world always starts at Y=0
        }
    }

    // ─────────────────────────── File helpers ────────────────────────

    private void loadFiles() {
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();

        homesFile = new File(plugin.getDataFolder(), "homes.yml");
        if (!homesFile.exists()) {
            try { homesFile.createNewFile(); }
            catch (IOException e) { plugin.getLogger().severe("Cannot create homes.yml: " + e.getMessage()); }
        }
        homesConfig = YamlConfiguration.loadConfiguration(homesFile);

        backFile = new File(plugin.getDataFolder(), "back.yml");
        if (!backFile.exists()) {
            try { backFile.createNewFile(); }
            catch (IOException e) { plugin.getLogger().severe("Cannot create back.yml: " + e.getMessage()); }
        }
        backConfig = YamlConfiguration.loadConfiguration(backFile);
    }

    private void saveHomesFile() {
        try { homesConfig.save(homesFile); }
        catch (IOException e) { plugin.getLogger().severe("Cannot save homes.yml: " + e.getMessage()); }
    }

    private void saveBackFile() {
        try { backConfig.save(backFile); }
        catch (IOException e) { plugin.getLogger().severe("Cannot save back.yml: " + e.getMessage()); }
    }

    // ─────────────────────────── Location serialisation ──────────────

    private void saveLocationToConfig(FileConfiguration config, String path, Location loc) {
        config.set(path + ".world", loc.getWorld().getName());
        config.set(path + ".x",     loc.getX());
        config.set(path + ".y",     loc.getY());
        config.set(path + ".z",     loc.getZ());
        config.set(path + ".yaw",   (double) loc.getYaw());
        config.set(path + ".pitch", (double) loc.getPitch());
    }

    private Location loadLocationFromConfig(FileConfiguration config, String path) {
        if (!config.contains(path + ".world")) return null;
        String worldName = config.getString(path + ".world");
        if (Bukkit.getWorld(worldName) == null) return null;

        return new Location(
                Bukkit.getWorld(worldName),
                config.getDouble(path + ".x"),
                config.getDouble(path + ".y"),
                config.getDouble(path + ".z"),
                (float) config.getDouble(path + ".yaw"),
                (float) config.getDouble(path + ".pitch")
        );
    }
}