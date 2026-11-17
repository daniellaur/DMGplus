**Download on Modrinth:** https://modrinth.com/mod/dmgplus

**This mod improves the gameplay quality for Dan's Minigames, aiming to deliver the best experience to all players from around the World!** _The mod is required to the join server._

~~----------------------------------------------------------------------------------------------------------------------------------~~

## 🧱 Block Dash: Client Sided Walls
Block Dash from start to end in client sided. This removes wall rubberbanding, gives perfect wall knockback and makes walls spawn perfectly timed. This is accomplished by sending a seed at the start of the game to the client, which the client decodes so every player sees the same combination of walls. The server is doing no work during the game; the wall visuals, physics and knockback all take place on the client.

## 🔫 Cow Strike: Client Sided Hitscan
Hitscan in Cow Strike if fully client sided. The client registers if the shooter hit a player with the DMG-47. It sends this packet to the server and damages the victim. Fighting players with higher ping can cause damage delay for the victim, since it takes time for this packet to travel to the server.

## 🗺️ Bingo: Topleft BingoCard
The BingoCard in Bingo is shown on the client’s screen. Whenever the bingocard is turned on, the server tells every client with DMGplus to draw the card in the top-left corner, so players don’t need a map in their offhand and chat no longer covers the list. The server only sends a new image of the card when something changes, like a team completing an item. Drawing and placing the card on screen all takes place on the client. Players without the mod get the card as a map item in their offhand instead.

## 🏁 Theme Race: Client Sided Jumppads
Jumppads around the server are client sided. Whenever a player jumps on a jumppad the client launches them instantly, so players don't experience a delay between jumping and being launched.
