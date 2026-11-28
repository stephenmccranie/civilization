# Survival

Day length, calories, movement, food, inventory limits, death and the player-facing interface. Crops live in [geography](geography.md#crops-and-harvests), cooking in [cooking](cooking.md), and carrying building blocks in [physics](physics.md#personal-block-carrying).

## Day and night

A full Overworld day/night cycle lasts **60 real minutes at 20 TPS**, with vanilla daylight/twilight/night proportions. NeoForge's fractional clock runs at one-third speed while simulation time advances normally, so machines, movement, crop ticks and other timers keep their rates. Sun, moon, daily schedules and moon phases follow the longer day; server lag stretches it as in vanilla. Sleeping and `/time set` behave normally.

The default is applied once per world without changing the current time; the `civilization_world_defaults` saved-data marker prevents reapplying it, and explicit NeoForge clock settings are respected. NeoForge saves and synchronizes the rate. Inspect it with `/neoforge day`, change it with `/neoforge day length set 60`, and restore vanilla's 20 minutes with `/neoforge day length set default`.

### Darkness

Where no light reaches it is black: a cave, mine or sealed room shows nothing until a torch, lantern or other light is placed, held or dropped there. Light levels, mob spawning and what each source lights are vanilla's; only what an unlit place looks like changes.

- **With Photon**, the glow the pack gives every place without sky light is removed, and its underground air no longer shows grey in the distance. A held torch lights the rock around the player through the pack's handheld light.
- **Without shaders**, vanilla's slight lift of every light level toward grey is removed, so the Brightness setting cannot make an unlit place visible; it still brightens whatever a light reaches. LambDynamicLights lights the surroundings of held and dropped sources.
- Night vision works as in vanilla. Other shader packs keep their own minimum light.

### Damp caves

Underground air is damp near water: fully beside it, less with distance and not at all 24 blocks away, measured to the nearest water in any direction, so a pool, a flooded passage and a river over or beside the rock all count. The client reads it once a second from the chunks it holds.

- **Drips.** Drops form on the rock overhead within 8 blocks of the viewer, fall and splash with vanilla's dripstone drop and its sound, more often the damper the air. They need no shaders.
- **Mist, with Photon.** Damp air is up to ten times as thick as the pack's underground air, so what lies far off fades sooner. It glows only by the light at the viewer, a held torch or lamp or the block light they stand in, and only as far as such a light carries; without a light it is as black as the rock. Without shaders there is no mist.

## Calories

One server-owned calorie reserve replaces vanilla hunger, saturation and exhaustion. Defaults:

| Rule | Value |
| --- | ---: |
| Capacity / initial reserve | 2,400 kcal |
| Walking/crouching | 0.10 kcal per block |
| Sprinting | 0.30 kcal per block (3× walking) |
| Rowing a vanilla boat/chest boat | 0.20 kcal per horizontal block while paddling (2× walking), plus ascent |
| Wheelbarrow handling | Walking or sprinting rate: 0.10 or 0.30 kcal per horizontal block traveled at the handles, including turns |
| Break ordinary block / light vegetation / crop | 3 / 0.25 / 1 kcal |
| Place block / plant crop / apply fertilizer | 2 / 1 / 1 kcal |
| Place cut slab / quarter beam / eighth cube | 1 / 0.5 / 0.25 kcal |
| Sleep | 50 kcal per in-game hour actually slept, including skipped hours |
| Successful melee attack | 3 kcal |
| Accepted coal-machine ignition strike | 1 kcal; failed spark still costs labor |
| Accepted anvil blow on metal at working heat, or grindstone stroke on diamonds | `blowKcal` (6 kcal) per unit in the stack; 5 blows on an iron anvil, 8 on a Stone Anvil or 5 strokes work it ([grade](manufacturing.md#grade)) |
| Natural healing | 20 kcal per half-heart, every 4 seconds |
| Minimum reserve to sprint | 100 kcal |
| Hunger effect | 2 kcal/second per level |
| Cold exposure | Up to 0.20 kcal/second ([rule](heat.md#comfort-and-cold)) |
| Depletion recovery threshold | 200 kcal |

- **Travel** costs distance × the gait's rate, whatever the speed: 100 blocks costs 10 kcal walking, 20 rowing or 30 sprinting. Speed bonuses never multiply the charge. Walking, sprinting and rowing count horizontal distance; swimming counts 3D distance. Every block of upward personal travel adds `ascentKcalPerBlock` (1 kcal), including stairs, ladders, swimming, a paddled boat floating up a river step or rapid, and the rising part of a jump, which is all a jump costs; descending refunds nothing. Movement is measured from server-accepted displacement.
- **Rowing** is charged only to the controlling player of a vanilla boat or chest boat while its paddles are active; passengers, drifting boats and powered Civilization vessels pay nothing. Rowing has its own distance counter.
- **River steps.** A vanilla boat or chest boat meeting water that stands at most a block above its top with open air over it, as at a step in a river's surface or up a rapid, floats up onto it instead of sinking under it; deeper water, or water under a ceiling, still sinks it and drops its rider.
- **Wheelbarrow handling** charges the walking rate, or the sprinting rate while sprinting, for actual handle travel, including reversing and turning, plus normal ascent; idle or blocked drive is free.
- **Not charged:** other riding, creative flight, elytra, teleports and abnormal large movement deltas; tool transformations, buckets, ranged attacks and automated or fake-player work.
- **Placement** of a cut piece costs the full-block rate × its volume; native slabs count as half blocks.
- **Sleep** charges `sleepKcalPerGameHour` on waking, for in-game time in bed including hours skipped when the night passes. There is no idle or offline drain.
- **Discounts:** [thermal comfort](heat.md#comfort-and-cold) and [cooked meals](cooking.md#meal-benefit) reduce labor and travel costs.
- **Depletion:** at zero, basic actions continue without debt, mining runs at 25% speed, sprinting and natural healing stop, and starvation alone stops at three hearts; other damage remains dangerous. Eating up to 200 kcal clears depletion. The reserve and depletion persist through death, dimension changes and relog.
- **Healing** needs enough calories, no depletion and the `naturalRegeneration` game rule, and stops for 30 seconds after another player's hit takes health; harm from anything else does not pause it. Saturation grants no energy, and Peaceful does not refill food or health.
- **Bandage:** one Cloth crafts two. Hold use to bind a wound: every two seconds held mend one heart and spend one bandage, for the same 20 kcal per half-heart as natural healing, and holding on starts the next. Its user moves at an eating pace, and sprinting ends the binding with nothing spent. A bandage mends while a fresh wound keeps natural healing waiting; an unhurt player cannot start one, and a player too hungry to pay for the healing is told to eat first.
- **Removed healing and escapes:** totems of undying, enchanted golden apples, elytra, the mace, and potions of healing and regeneration in every strength and form are [retired](machines.md#retired-vanilla-items). Ender pearls stay but cannot be thrown. A golden apple keeps its absorption and gives no regeneration. Other potions and enchantments are unchanged, and a beacon still regenerates.
- Creative, Spectator and invulnerable players pay nothing.

**Emergency foraging:** empty both hands, crouch-right-click eligible natural ground and stay still and crouched for 10 seconds to receive a 25-kcal Foraged Morsel. Moving, changing equipment or any interruption cancels. Foraging is recovery, not efficient provisioning.

The ten-segment calorie HUD fills from right to left, shows the number and thresholds, and hides with F1.

Settings are in the world's `serverconfig/civilization-server.toml` (stop the world before editing); costs, thresholds and food values are synchronized to clients. `/civilization status` and `/civilization calories` inspect state; operator `/civilization calories set` and `reset` are development tools.

## Movement

Ordinary level-ground travel settles at **3.2 blocks/s walking** and **4.6 blocks/s sprinting** at 20 TPS. Sneaking keeps its proportional slowdown and jump height is native. Airborne acceleration follows the walking/sprinting gait, and the forward sprint-jump impulse gives repeated sprint-jumping about **5.52 blocks/s**, roughly 20% faster than sprinting: a momentum bonus, not a velocity cap. Ice, slopes, effects, equipment and tick rate change these figures. Creative and spectator flight run at twice vanilla's speed, about 22 blocks/s or 43 sprinting; vehicles and mobs keep their own speeds.

### Street paving

Craft 2 **Street Pavers** from 1 brick block and 1 stone-brick block (shapeless, volume-preserving); pavers depend on Kiln bricks. Street Pavers, their slabs and stairs, and exposed cut-piece surfaces of them give **+25% ground movement speed**: about **4.00 blocks/s walking** and **5.75 sprinting**. Mixed cut assemblies check the actual supporting surface, and buried paving does not count. The bonus changes ground acceleration only: friction, jump height, FOV and calories per block are unchanged, and it adds nothing airborne, swimming, in vehicles or in creative flight. Momentum carries naturally off the road. The block tag `civilization:road_paving` owns the eligible materials. Paver slabs come from the saw ([cutting](cutting.md)). The paver texture is one world-aligned 8×8-block painting at 64 pixels per block.

### Trampled grass

With Grassier Grass installed on the client ([version gate](README.md#optional-mods)), walking wears down its grass blades:

- Player travel adds a footfall every 0.8 blocks along grass blocks, including continuous walking and sprint-jumping. Ordinary hops keep the distance counter and sample the grass beneath the airborne route, up to 1.6 blocks above the first physical surface and 20 airborne ticks after ground contact.
- Every four footfalls on the same grass block shorten its blades by another 10% of their configured height, reaching 20% after 32 footfalls. Wear never recovers.
- Standing still, flight, swimming, riding, large teleports, bridges, fluid, unloaded terrain and high falls add no wear. Vanilla grass blocks, plants, collision and movement speed are unchanged.
- Civilization also disables Grassier Grass's automatic white snow tint on blades, including in cold or high areas in clear weather and when rendering through snow is enabled. Blades keep their normal biome tint; snow blocks, snowfall, accumulation, biome temperature and the mod's visibility settings are unchanged.

The server stores sparse counts in chunk attachments (at most 16,384 grass positions per chunk, eight bytes per saved cell before NBT/compression; capped cells keep their wear without further writes) and sends visible wear stages to players tracking the chunk, including when they start watching it. Partial counts cause no network or mesh update. Stage changes are batched per chunk and tick and dirty only the affected vertical sections through Grassier Grass's asynchronous build budget; height is applied when cached geometry is built, with no per-frame scan. Both sides need Civilization. Grassier Grass is optional client rendering and is not bundled; the client mixins check its version and snow/mesh/cache signatures and leave an unverified version unchanged with a log warning.

## Food

Bread is worth 500 kcal and cooked beef or pork 700 by default. Raw beef and pork give 300 kcal, raw chicken, mutton, rabbit and salmon 225 and raw cod 150; a [campfire](cooking.md#campfire) roast gives halfway between raw and stove-cooked, such as 500 for beef. Sweet and glow berries stay at 75 so they never undercut farmland. Every vanilla food has an explicit value; server overrides take precedence, and unknown mod food uses nutrition × `fallbackKcalPerNutrition` (100). A cake slice is `cakeSliceKcal` (200). Food tooltips show kcal; food effects and eating animations remain. Excess above capacity is discarded.

Three bread craft one **Field Ration** worth exactly three times the configured bread value (1,500 kcal by default).

Cows, mooshrooms, pigs, hoglins, sheep, chickens and rabbits drop one raw meat each, with no Looting bonus; hides, wool and other drops are unchanged. Raw meat is cooked on a [Cooking Stove](cooking.md#cooking-stove).

## Inventory

Ordinary 64-item stacks hold **32**, including custom items; 16-item stacks and unstackable items keep their limits. Building blocks are carried in a single offhand stack ([personal block carrying](physics.md#personal-block-carrying)) and in a worn [backpack](physics.md#backpack). One log, wood, stem or hyphae block (stripped or not) makes one plank, as does one bamboo block.

## Death and the loot bag

A player who dies leaves one **loot bag** where they fell, holding everything they carried: inventory, armour, offhand, accessories and a worn backpack with its contents beside it. Nothing scatters as loose items and no experience orbs drop. A bag holds 54 stacks; a death that drops more leaves further bags on the same spot. With `keepInventory` on, nothing is dropped and no bag appears.

- **Opening.** Right-click the bag. One left on the [frontier](ownership-trade.md#safe-zones-and-the-frontier) opens for anyone. One left inside a safe zone opens only for the player who died, and says so to anyone else. Which it is was fixed at the death: a marked player's bag is open wherever they died, and a claim that later lapses or appears changes nothing.
- **Take only.** Goods come out and never go in, by hand or by hopper. An emptied bag vanishes.
- **Tiers.** The most valuable single item sets the tier, never the amount: a **strongbox** for gold, diamond and netherite goods, uranium and refined fuel; a **satchel** for iron and steel goods, firearms and ammunition; a **sack** for everything else. The two lists are the item tags `civilization:strongbox_goods` and `civilization:satchel_goods`.
- **Decay.** A sack lasts **1 hour**, a satchel **1 day** and a strongbox **1 week** of real time, counted whether or not the area is loaded or the server is running, and the same inside claims. When the goods that set the tier are taken, the bag drops to the tier of what is left and has at most that tier's lifetime remaining. At the end the bag and whatever is still in it are gone. Until then nothing destroys or moves it: not damage, fire, lava, explosions or pistons.
- **Experience.** Three quarters of the player's experience goes into the bag, and the first player to open it receives it. Experience never sets the tier.
- **Where it lies.** The bag falls to the ground below the death. A player who falls out of the world leaves it where they last stood.

The tier shows from across a field: a pale burlap sack tied with hemp cord, a brown leather satchel with a flap and shoulder strap, or a black-steel strongbox with a gold pinstripe. The bag stands facing the way its owner faced, and its name shows its owner and tier. A bag has no map marker. Bags on moving vessels are untested.

## Interface

All custom items are in the **Civilization** creative tab, marked with the kiln icon: machines first, then ingredients and foods. New items in the mod's namespace join it automatically and remain in creative search. Item tooltips give short purpose, control and safety hints; construction bills and processing details belong to the placed guides, machine screens and [JEI](machines.md#jei).

### Interface scale

With GUI Scale set to **Auto**, Civilization picks one scale step per 360 pixels of window height (3× at 1080p, 4× at 1440p, 6× at 4K, never more than fits), so the interface keeps the same share of the screen at every resolution; vanilla Auto would take the largest scale that fits. Explicit GUI scales and the slider's range are unchanged.

Chat is sized from the window rather than the GUI scale: its text size and width options apply as if the GUI scale were the window height over 360 without rounding (3 at 1080p, 4 at 1440p), never below 1080p's 3 and never wider than the window allows. Chat therefore looks the same at every GUI scale setting, keeps its 1080p size in smaller windows such as a 768p laptop or a windowed game, and grows with larger ones. Both rules are client-only.

### Welcome message

On every join the server sends an 18-line framed getting-started card in chat: offhand block carrying, calories, retired furnaces; six numbered steps from the Stone Saw through building and lighting the [Kiln](machines.md#kiln) to the Foundry; then food, foraging, where iron tools come from, Land Controller claims and JEI's **R**/**U** lookups; and an invitation to give feedback in ordinary chat. It fits the pack's closed chat (20 lines) without wrapping at the pack's chat size and width. It is plain server chat, so any client shows it; the text lives in `Welcome.java`.

### Player-list ping

Hold **Tab** to see each player's round-trip latency beside their name, such as `42 ms`. The server sends one native ping probe per second and shows the mean of replies received during the last five seconds; client frame stalls and queued traffic count. A new connection shows `-- ms` until a reply arrives, and a probe unanswered after five seconds shows a lower bound such as `≥ 6000 ms`. Samples are bounded, expire automatically and clear on disconnect or server stop. Team formatting and custom tab names are kept. This uses Minecraft's ping/pong packets and tab display-name updates, so protocol-compatible clients need no update; native connection timeouts are unchanged.

## Energy journal

The world-local `civilization-energy/energy-current.jsonl` records player calorie and production events (such as `sleep`, `row`, `push_wheelbarrow`, `anvil_strike`, `grindstone_cut` and `cold_exposure`) and separate machine records (such as `coal_fire_fuel` and structure breaks). Movement is aggregated, and machine records carry no invented player attribution. The asynchronous journal is bounded (8,192 queued entries, 16 MiB files, eight backups) and best effort: crashes, overflow or disk failures can lose records. It is a diagnostic log, not an inventory, payment or ownership ledger.

## Save compatibility

Over-limit non-block stacks in older saves are not migrated. Extra block stacks and filled portable containers go to the `/civilization recoverblocks` balance ([physics](physics.md#personal-block-carrying)).
