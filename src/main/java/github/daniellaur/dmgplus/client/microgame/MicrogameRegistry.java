package github.daniellaur.dmgplus.client.microgame;

import github.daniellaur.dmgplus.client.microgame.games.BigDigGame;
import github.daniellaur.dmgplus.client.microgame.games.CraftRushGame;
import github.daniellaur.dmgplus.client.microgame.games.ElytraGame;
import github.daniellaur.dmgplus.client.microgame.games.ParkourGame;
import github.daniellaur.dmgplus.client.microgame.games.FishingGame;
import github.daniellaur.dmgplus.client.microgame.games.MinecartGame;
import github.daniellaur.dmgplus.client.microgame.games.NoteBlockGame;
import github.daniellaur.dmgplus.client.microgame.games.SurviveGame;
import github.daniellaur.dmgplus.client.microgame.games.SweeperGame;
import github.daniellaur.dmgplus.client.microgame.games.VillageDefenseGame;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Game ids the Super Steve plugin can ask for. Adding a game = one class + one line here, plus
 * the same id in the plugin's game list (MicrogameSession).
 */
public final class MicrogameRegistry {

    private static final Map<String, Supplier<Microgame>> GAMES = Map.ofEntries(
            // Team games (games 1-3)
            Map.entry("bigdig", BigDigGame::new),
            Map.entry("defense", VillageDefenseGame::new),
            Map.entry("elytra", ElytraGame::new),
            // Solo games (games 4-10)
            Map.entry("survive", SurviveGame::new),
            Map.entry("parkour", ParkourGame::new),
            Map.entry("noteblock", NoteBlockGame::new),
            Map.entry("sweeper", SweeperGame::new),
            Map.entry("craft", CraftRushGame::new),
            Map.entry("minecart", MinecartGame::new),
            Map.entry("fishing", FishingGame::new)
    );

    private MicrogameRegistry() {
    }

    /** A fresh game instance, or null if this mod version doesn't know the id. */
    public static Microgame create(String id) {
        Supplier<Microgame> factory = GAMES.get(id);
        return factory == null ? null : factory.get();
    }
}
