# Barrows Gloves Route (RuneLite plugin prototype)

A sidebar companion for the multi-quest Barrows gloves route (20 trips, 8 training stops, 104 quests, 175 QP).
It works alongside Quest Helper: this plugin tells you *which* quest step and *what to withdraw*;
Quest Helper handles the in-quest highlights.

## What it does

- **Sidebar panel** showing the trip you're on, its withdraw lists and its numbered steps.
- **Auto-ticking steps** from your quest log: a step that starts a quest ticks when the quest starts,
  a step that finishes one ticks when it's done. Training stops tick from your real skill levels.
  Middle steps of a long quest, and bank steps, are ticked by hand (click the checkbox).
- **Follows your progress**: it jumps to the first trip with anything left. Use *Prev / Next* to look
  ahead, *Current* to snap back.
- **Withdraw checks**: the active withdraw list shows have/need counts for what's in your inventory
  and worn gear. Grey items (food, gear, runes, a few uncertain names) are shown but not checked.
- **Bank highlights**: items you still need for the active list are outlined in the bank.
- **Missing-item warning**: closing the bank lists anything still missing in chat.

Hand ticks are saved per account (RuneScape profile).

## Run it (developer mode)

You need a JDK 11 or newer and an internet connection (Gradle downloads RuneLite).

1. Unzip this folder.
2. In a terminal in the folder, run `./gradlew run` (Windows: `gradlew.bat run`).
   RuneLite starts in developer mode with the plugin loaded.
   Or open the folder in IntelliJ IDEA and run `BarrowsGlovesPluginTest` under `src/test/java`.
3. Log in, open the glove icon in the sidebar.

Unit tests: `./gradlew test` (checks the route data loads, every quest name exists in RuneLite,
each quest finishes exactly once, and the tracking logic).

## Changing the route

The route lives in `src/main/resources/com/barrowsgloves/route.json`. Each section has
`banks` (withdraw lists: `label`, `qty`, and `names` = in-game item names; `"*pickaxe"` matches
any pickaxe, `"Antipoison*"` any dose; `null` = not checked) and `steps` (`criteria` link a step
to a quest by its RuneLite `Quest` enum name with `need` = `STARTED`, `FINISHED` or `PART`).

## Limits

- Highlights only: no clicks or input are automated (RuneLite rules).
- Steps inside a quest come from the trip sheets, not from Quest Helper; open the quest in
  Quest Helper for NPC, object and dialogue highlights.
- Noted items don't count as "in hand".
- Built and tested against stubs of the RuneLite API in a sandbox without the real client;
  first run on a real client may surface small issues.
